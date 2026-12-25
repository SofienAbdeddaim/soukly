package com.soukly.listing.imports;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import com.soukly.listing.imports.ImportColumns.Column;
import com.soukly.listing.imports.ImportRepository.Row;
import com.soukly.listing.imports.ImportViews.ColumnView;
import com.soukly.listing.imports.ImportViews.Detail;
import com.soukly.listing.imports.ImportViews.ImportStatus;
import com.soukly.listing.imports.ImportViews.Published;
import com.soukly.listing.imports.ImportViews.RowStatus;
import com.soukly.listing.imports.ImportViews.RowView;
import com.soukly.listing.imports.ImportViews.SheetView;
import com.soukly.listing.imports.ImportViews.Summary;
import com.soukly.listing.imports.SheetReader.Sheet;
import com.soukly.listing.listing.DraftLimitReachedException;
import com.soukly.listing.listing.FieldError;
import com.soukly.listing.listing.ImportedListings;
import com.soukly.listing.listing.ImportedListings.Match;
import com.soukly.listing.listing.InvalidListingException;
import com.soukly.listing.listing.ListingIncompleteException;
import com.soukly.listing.listing.ListingStatus;
import com.soukly.listing.photo.ImportedPhotos;
import com.soukly.listing.photo.ListingPhotos;
import com.soukly.listing.photo.PhotoLimitReachedException;
import com.soukly.listing.photo.PhotoRejectedException;
import com.soukly.listing.photo.PhotoService;
import com.soukly.listing.photo.PhotoView;
import com.soukly.listing.referential.CategoryFamily;
import com.soukly.listing.seller.SellerPros;

import jakarta.annotation.PreDestroy;

/**
 * Bulk import of a pro's own stock (PRO-02). The upload reads the spreadsheet and checks every row with the rules of
 * the publish form before anything is created; the drafts of the valid rows and their photos are then made in the
 * background, a few rows at a time. The pro fixes or skips the rows in error, then publishes the drafts of the import
 * with one share choice. A row whose {@code ref} the pro imported before updates that listing instead.
 *
 * <p>
 * Nothing is fetched from the file: no link is followed, no formula evaluated. The spreadsheet is deleted once read;
 * the copies of the photos are deleted once no row is left to fix, and at the latest after
 * {@link ImportProperties#filesTtl()} ({@link ImportCleanup}). Cells and file names are never logged.
 */
@Service
@EnableConfigurationProperties(ImportProperties.class)
public class ImportService {

    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    static final int LIST_LIMIT = 50;
    private static final String SHEET_FILE = "sheet";
    private static final String ROW = "row";

    private final ImportRepository repository;
    private final ImportColumns columns;
    private final RowChecker checker;
    private final ImportedListings listings;
    private final ImportedPhotos photos;
    private final ListingPhotos listingPhotos;
    private final PhotoService photoService;
    private final SellerPros pros;
    private final ImportProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ExecutorService workers;

    ImportService(ImportRepository repository, ImportColumns columns, RowChecker checker, ImportedListings listings,
            ImportedPhotos photos, ListingPhotos listingPhotos, PhotoService photoService, SellerPros pros,
            ImportProperties properties, PlatformTransactionManager transactions, Clock clock) {
        this.repository = repository;
        this.columns = columns;
        this.checker = checker;
        this.listings = listings;
        this.photos = photos;
        this.listingPhotos = listingPhotos;
        this.photoService = photoService;
        this.pros = pros;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
        this.workers = Executors.newFixedThreadPool(Math.max(1, properties.workers()),
                Thread.ofPlatform().name("listing-import-", 1).daemon().factory());
    }

    @PreDestroy
    void stop() {
        workers.shutdownNow();
    }

    /**
     * Reads and checks the file, saves its rows, and starts making the drafts of the valid ones.
     *
     * @param photoFiles images and zip archives of images, named as in the photos column
     * @throws NotAProException        the seller has no open shop
     * @throws ImportRefusedException  the file or the photos cannot be used; nothing was saved
     */
    public Detail start(UUID ownerId, MultipartFile file, List<MultipartFile> photoFiles) {
        if (!pros.isPro(ownerId)) {
            throw new NotAProException();
        }
        if (file == null || file.isEmpty()) {
            throw new ImportRefusedException("file.required");
        }
        if (file.getSize() > properties.maxSheetSize().toBytes()) {
            throw new ImportRefusedException("file.too-large");
        }
        UUID id = UUID.randomUUID();
        Path directory = directory(id);
        try {
            Files.createDirectories(directory);
            List<Sheet> sheets;
            Path sheetFile = directory.resolve(SHEET_FILE);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, sheetFile);
            }
            try {
                sheets = new SheetReader(properties.maxRows()).read(sheetFile, file.getOriginalFilename());
            } catch (SheetReader.UnreadableFileException e) {
                throw new ImportRefusedException(e.code());
            } finally {
                Files.deleteIfExists(sheetFile);
            }
            PhotoIntake intake = new PhotoIntake(directory, properties.maxPhotoSize().toBytes(),
                    properties.maxPhotosSize().toBytes(), properties.maxZipEntries());
            for (MultipartFile photo : photoFiles == null ? List.<MultipartFile>of() : photoFiles) {
                try (InputStream in = photo.getInputStream()) {
                    intake.add(photo.getOriginalFilename(), in);
                } catch (PhotoIntake.RefusedException e) {
                    int colon = e.code().indexOf(':');
                    throw colon < 0 ? new ImportRefusedException(e.code())
                            : new ImportRefusedException(e.code().substring(0, colon), e.code().substring(colon + 1));
                }
            }
            Map<String, String> files = intake.files();
            List<Row> rows = check(ownerId, id, sheets, files.keySet());
            if (rows.isEmpty()) {
                throw new ImportRefusedException("file.no-rows");
            }
            Instant now = clock.instant();
            transaction.executeWithoutResult(status -> {
                repository.insert(id, ownerId, fileName(file.getOriginalFilename()), rows.size(), files, now);
                rows.forEach(row -> repository.insertRow(row, now));
            });
        } catch (IOException e) {
            delete(directory);
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            delete(directory);
            throw e;
        }
        process(ownerId, id);
        return detail(ownerId, id);
    }

    public List<Summary> list(UUID ownerId) {
        return repository.list(ownerId, LIST_LIMIT);
    }

    public Detail detail(UUID ownerId, UUID id) {
        Summary summary = repository.summary(ownerId, id).orElseThrow(ImportNotFoundException::new);
        List<RowView> rows = repository.rows(id).stream()
                .map(row -> new RowView(row.sheet(), row.rowNumber(), row.ref(), row.status(), row.cells(),
                        row.errors(), row.warnings(), row.listingId()))
                .toList();
        Map<String, SheetView> sheets = new LinkedHashMap<>();
        for (RowView row : rows) {
            sheets.computeIfAbsent(row.sheet(), name -> {
                Optional<CategoryFamily> family = family(name);
                List<ColumnView> views = columnsOf(family).stream()
                        .map(column -> new ColumnView(column.code(), column.label())).toList();
                return new SheetView(name, family.map(CategoryFamily::code).orElse(null), views);
            });
        }
        return new Detail(summary, List.copyOf(sheets.values()), rows);
    }

    /**
     * New cells of a row in error (or not yet made), checked again; a valid row gets its listing at once.
     *
     * @throws RowLockedException the row is done, published or its import is still running
     */
    public Detail fix(UUID ownerId, UUID id, String sheet, int rowNumber, Map<String, String> cells) {
        Row checked = transaction.execute(status -> {
            Row row = lockedRow(ownerId, id, sheet, rowNumber);
            if (row.status() != RowStatus.ERROR && row.status() != RowStatus.VALID
                    && row.status() != RowStatus.SKIPPED) {
                throw new RowLockedException();
            }
            Map<String, String> clean = new LinkedHashMap<>();
            Set<String> known = new HashSet<>();
            columnsOf(family(sheet)).forEach(column -> known.add(column.code()));
            cells.forEach((code, value) -> {
                if (known.contains(code) && value != null && !value.isBlank()) {
                    clean.put(code, value.strip());
                }
            });
            Row result = checkRow(ownerId, id, sheet, rowNumber, clean, family(sheet),
                    repository.files(id).keySet(), refsOfOthers(id, sheet, rowNumber));
            repository.updateCells(result, clock.instant());
            repository.touch(id, clock.instant());
            return result;
        });
        if (checked.status() == RowStatus.VALID) {
            processRow(ownerId, checked, repository.files(id));
        }
        return detail(ownerId, id);
    }

    /** Leaves a row in error out of the import, or takes it back ({@code skip} false). */
    public Detail skip(UUID ownerId, UUID id, String sheet, int rowNumber, boolean skip) {
        transaction.executeWithoutResult(status -> {
            Row row = lockedRow(ownerId, id, sheet, rowNumber);
            RowStatus from = skip ? RowStatus.ERROR : RowStatus.SKIPPED;
            if (row.status() != from) {
                throw new RowLockedException();
            }
            repository.setStatus(id, sheet, rowNumber, skip ? RowStatus.SKIPPED : RowStatus.ERROR, clock.instant());
            repository.touch(id, clock.instant());
        });
        return detail(ownerId, id);
    }

    /**
     * Publishes every draft of the import with one share choice (SOC-03). The posts on the social networks are
     * spaced by social-publisher ({@code soukly.social.posts.pacing.per-seller}).
     *
     * @param shareTo networks of the seller to post on, empty for none
     */
    public Published publish(UUID ownerId, UUID id, List<String> shareTo, Boolean houseShare) {
        Summary summary = repository.summary(ownerId, id).orElseThrow(ImportNotFoundException::new);
        if (summary.status() == ImportStatus.PROCESSING) {
            throw new RowLockedException();
        }
        int published = 0;
        int failed = 0;
        for (Row row : repository.publishable(id)) {
            try {
                listings.publish(ownerId, row.listingId(), shareTo == null ? List.of() : shareTo, houseShare);
                repository.setStatus(id, row.sheet(), row.rowNumber(), RowStatus.PUBLISHED, clock.instant());
                published++;
            } catch (InvalidListingException e) {
                // The share choice itself (a network the seller did not connect): the same for every row
                throw e;
            } catch (RuntimeException e) {
                log.info("Import {}: a draft could not be published ({})", id, e.getClass().getSimpleName());
                failed++;
            }
        }
        repository.touch(id, clock.instant());
        return new Published(published, failed);
    }

    private List<Row> check(UUID ownerId, UUID id, List<Sheet> sheets, Set<String> files) {
        List<Row> rows = new ArrayList<>();
        Set<String> refs = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (Sheet sheet : sheets) {
            if (sheet.lines().isEmpty()) {
                continue;
            }
            Optional<CategoryFamily> family = sheet.name().isEmpty() ? Optional.empty()
                    : columns.familyOfSheet(sheet.name());
            Map<Integer, Column> headers = ImportColumns.headers(sheet.lines().get(0), columnsOf(family));
            if (!headers.values().stream().map(Column::code).toList()
                    .containsAll(List.of(ImportColumns.REF, ImportColumns.TITLE))) {
                // Instructions, lists of values or other sheets of the pro
                continue;
            }
            String name = uniqueName(sheet.name(), family, names);
            for (int i = 1; i < sheet.lines().size(); i++) {
                Map<String, String> cells = RowChecker.cells(sheet.lines().get(i), headers);
                if (cells.isEmpty()) {
                    continue;
                }
                rows.add(checkRow(ownerId, id, name, i + 1, cells, family, files, refs));
                String ref = cells.get(ImportColumns.REF);
                if (ref != null) {
                    refs.add(ref.strip());
                }
            }
        }
        return rows;
    }

    /** The sheet name kept for the rows: the family code, so that it is found again whatever the language. */
    private static String uniqueName(String sheetName, Optional<CategoryFamily> family, Set<String> taken) {
        String base = family.map(CategoryFamily::code).orElse(sheetName.isEmpty() ? "csv" : sheetName);
        String name = base;
        for (int n = 2; !taken.add(name); n++) {
            name = base + "-" + n;
        }
        return name;
    }

    private Row checkRow(UUID ownerId, UUID id, String sheet, int rowNumber, Map<String, String> cells,
            Optional<CategoryFamily> family, Set<String> files, Set<String> otherRefs) {
        RowChecker.Checked checked = checker.check(cells, family, files);
        List<RowError> errors = new ArrayList<>(checked.errors());
        if (checked.ref() != null && otherRefs.contains(checked.ref())) {
            errors.add(0, new RowError(ImportColumns.REF, "ref.duplicate", checked.ref()));
        }
        List<RowError> warnings = new ArrayList<>();
        if (errors.isEmpty()) {
            Optional<Match> match = listings.byRef(ownerId, checked.ref());
            String title = checked.body().path("title").asString(null);
            Long price = checked.body().has("price") ? checked.body().get("price").asLong() : null;
            String category = checked.body().path("categoryCode").asString(null);
            if (match.isEmpty() && listings.looksLikeDuplicate(ownerId, title, price, category, null)) {
                warnings.add(RowError.of(ROW, "row.duplicate"));
            }
        }
        return new Row(id, sheet, rowNumber, checked.ref(), errors.isEmpty() ? RowStatus.VALID : RowStatus.ERROR,
                cells, List.copyOf(errors), List.copyOf(warnings), null);
    }

    private Set<String> refsOfOthers(UUID id, String sheet, int rowNumber) {
        Set<String> refs = new HashSet<>();
        for (Row row : repository.rows(id)) {
            if (row.ref() != null && row.status() != RowStatus.SKIPPED
                    && !(row.sheet().equals(sheet) && row.rowNumber() == rowNumber)) {
                refs.add(row.ref());
            }
        }
        return refs;
    }

    /** Makes the drafts of the valid rows in the background, then marks the import READY. */
    private void process(UUID ownerId, UUID id) {
        Map<String, String> files = repository.files(id);
        List<Row> valid = repository.rows(id).stream().filter(row -> row.status() == RowStatus.VALID).toList();
        List<CompletableFuture<Void>> tasks = valid.stream()
                .map(row -> CompletableFuture.runAsync(() -> processRow(ownerId, row, files), workers)).toList();
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).whenComplete((done, error) -> {
            repository.setImportStatus(id, error == null ? ImportStatus.READY : ImportStatus.FAILED, clock.instant());
            if (error != null) {
                log.error("Import {} stopped: {}", id, error.getClass().getSimpleName());
            }
        });
    }

    /** Creates or updates the listing of a valid row, then adds its photos. */
    void processRow(UUID ownerId, Row row, Map<String, String> files) {
        Path directory = directory(row.importId());
        RowChecker.Checked checked = checker.check(row.cells(), family(row.sheet()), files.keySet());
        if (!checked.errors().isEmpty()) {
            repository.processed(row, RowStatus.ERROR, null, null, checked.errors(), clock.instant());
            return;
        }
        UUID listingId = null;
        String action = null;
        try {
            Optional<Match> match = listings.byRef(ownerId, checked.ref());
            boolean addPhotos;
            if (match.isPresent()) {
                listingId = match.get().id();
                action = "UPDATE";
                boolean draft = match.get().status() == ListingStatus.DRAFT;
                listings.update(ownerId, listingId, checked.body().deepCopy(), !draft);
                // The photos of a published listing stay (it must keep at least one): changed from its page
                addPhotos = draft;
                if (draft) {
                    for (PhotoView photo : listingPhotos.ready(listingId)) {
                        photoService.delete(ownerId, listingId, photo.id());
                    }
                }
            } else {
                listingId = listings.create(ownerId, checked.body(), checked.ref());
                action = "CREATE";
                addPhotos = true;
            }
            if (addPhotos) {
                for (String name : checked.photos()) {
                    String copy = files.get(name.toLowerCase(java.util.Locale.ROOT));
                    try {
                        photos.add(ownerId, listingId, directory.resolve(copy));
                    } catch (PhotoRejectedException e) {
                        throw new RowFailure(new RowError(ImportColumns.PHOTOS, e.rejection().code(), name));
                    }
                }
            }
            repository.processed(row, match.isPresent() ? RowStatus.UPDATED : RowStatus.CREATED, listingId, action,
                    List.of(), clock.instant());
        } catch (RowFailure e) {
            repository.processed(row, RowStatus.ERROR, listingId, action, List.of(e.error), clock.instant());
        } catch (InvalidListingException e) {
            repository.processed(row, RowStatus.ERROR, listingId, action, errorsOf(e), clock.instant());
        } catch (DraftLimitReachedException e) {
            repository.processed(row, RowStatus.ERROR, null, null,
                    List.of(new RowError(ROW, "drafts.limit-reached", String.valueOf(e.limit()))), clock.instant());
        } catch (PhotoLimitReachedException e) {
            repository.processed(row, RowStatus.ERROR, listingId, action,
                    List.of(new RowError(ImportColumns.PHOTOS, "photos.too-many", String.valueOf(e.limit()))),
                    clock.instant());
        } catch (ListingIncompleteException e) {
            repository.processed(row, RowStatus.ERROR, listingId, action,
                    List.of(RowError.of(ImportColumns.PHOTOS, "photos.required")), clock.instant());
        } catch (RuntimeException e) {
            log.warn("Import {}: a row could not be made ({})", row.importId(), e.getClass().getSimpleName());
            repository.processed(row, RowStatus.ERROR, listingId, action,
                    List.of(RowError.of(ROW, "row.failed")), clock.instant());
        }
    }

    private static List<RowError> errorsOf(InvalidListingException e) {
        List<RowError> errors = new ArrayList<>();
        for (FieldError error : e.errors()) {
            String field = error.field();
            String column = field.startsWith("attributes.")
                    ? ImportColumns.ATTRIBUTE_PREFIX + field.substring("attributes.".length())
                    : switch (field) {
                        case "categoryCode" -> ImportColumns.CATEGORY;
                        case "priceMode", "price" -> ImportColumns.PRICE;
                        case "governorateCode" -> ImportColumns.GOVERNORATE;
                        case "delegationCode" -> ImportColumns.DELEGATION;
                        default -> field;
                    };
            errors.add(RowError.of(column, error.code()));
        }
        return errors.isEmpty() ? List.of(RowError.of(ROW, "row.failed")) : errors;
    }

    private Row lockedRow(UUID ownerId, UUID id, String sheet, int rowNumber) {
        if (!repository.lock(ownerId, id)) {
            throw new ImportNotFoundException();
        }
        Summary summary = repository.summary(ownerId, id).orElseThrow(ImportNotFoundException::new);
        if (summary.status() == ImportStatus.PROCESSING) {
            throw new RowLockedException();
        }
        return repository.row(id, sheet, rowNumber).orElseThrow(ImportNotFoundException::new);
    }

    private Optional<CategoryFamily> family(String sheet) {
        return columns.family(sheet.replaceAll("-\\d+$", ""));
    }

    private List<Column> columnsOf(Optional<CategoryFamily> family) {
        return family.map(columns::of).orElseGet(columns::all);
    }

    Path directory(UUID id) {
        return properties.workDirectory().resolve(id.toString());
    }

    /** Deletes the work directory of an import: its photo copies. */
    void delete(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    log.warn("Could not delete an import file: {}", e.getClass().getSimpleName());
                }
            });
        } catch (IOException e) {
            log.warn("Could not delete an import directory: {}", e.getClass().getSimpleName());
        }
    }

    private static String fileName(String name) {
        String base = PhotoIntake.baseName(name);
        return base.length() > 200 ? base.substring(0, 200) : base;
    }

    private static final class RowFailure extends RuntimeException {

        private final RowError error;

        RowFailure(RowError error) {
            super(null, null, false, false);
            this.error = error;
        }
    }
}
