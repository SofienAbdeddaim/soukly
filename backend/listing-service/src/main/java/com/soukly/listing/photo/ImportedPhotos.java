package com.soukly.listing.photo;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.soukly.listing.listing.ListingService;

/**
 * Photos of an import (PRO-02): files the pro sent with their spreadsheet, already on the disk of the service. Each
 * one is checked by its bytes (JPEG, PNG, WebP or HEIC, never by its name), turned into a JPEG original of at most
 * {@value #ORIGINAL_SIDE} px (so that HEIC and large camera files fit), then goes through the conversion of ANN-02 as
 * if the browser had uploaded it.
 */
@Service
public class ImportedPhotos {

    /** HEIC/HEIF brands of the {@code ftyp} box. */
    private static final Set<String> HEIF_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1",
            "msf1");
    private static final int ORIGINAL_SIDE = 2400;

    private final ListingService listings;
    private final PhotoService photos;
    private final PhotoRepository repository;
    private final PhotoStorage storage;
    private final Vips vips;
    private final PhotoProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    ImportedPhotos(ListingService listings, PhotoService photos, PhotoRepository repository, PhotoStorage storage,
            Vips vips, PhotoProperties properties, PlatformTransactionManager transactions, Clock clock) {
        this.listings = listings;
        this.photos = photos;
        this.repository = repository;
        this.storage = storage;
        this.vips = vips;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /** Whether the first bytes of a file are those of an accepted image, HEIC included. */
    public static boolean isImage(byte[] head) {
        return ImageFormat.detect(head).isPresent() || isHeif(head);
    }

    /** Bytes {@link #isImage(byte[])} needs. */
    public static int signatureLength() {
        return ImageFormat.SIGNATURE_LENGTH;
    }

    /**
     * Adds the file as the last photo of a listing of {@code ownerId}, READY when this returns.
     *
     * @throws PhotoRejectedException     the file cannot become a photo
     * @throws PhotoLimitReachedException the listing has the maximum number of photos
     */
    public PhotoView add(UUID ownerId, UUID listingId, Path file) {
        Path directory = null;
        try {
            byte[] head;
            try (InputStream in = Files.newInputStream(file)) {
                head = in.readNBytes(ImageFormat.SIGNATURE_LENGTH);
            }
            Optional<ImageFormat> format = ImageFormat.detect(head);
            if (format.isEmpty() && !isHeif(head)) {
                throw new PhotoRejectedException(PhotoRejection.UNSUPPORTED_FORMAT);
            }
            Instant deadline = Instant.now().plus(properties.conversionTimeout());
            directory = Files.createTempDirectory("soukly-import-photo-");
            Path source = directory.resolve("source." + format.map(ImageFormat::extension).orElse("heic"));
            Files.copy(file, source);
            Vips.Dimensions dimensions = vips.dimensions(source, deadline);
            if (dimensions.pixels() > properties.maxPixels()) {
                throw new PhotoRejectedException(PhotoRejection.TOO_MANY_PIXELS);
            }
            Path original = directory.resolve("original.jpg");
            vips.normalize(source, original, ORIGINAL_SIDE, deadline);
            UUID photoId = UUID.randomUUID();
            long bytes = Files.size(original);
            transaction.executeWithoutResult(status -> {
                listings.lockForPhotos(ownerId, listingId);
                if (repository.countActive(listingId) >= properties.maxPerListing()) {
                    throw new PhotoLimitReachedException(properties.maxPerListing());
                }
                repository.insertPending(photoId, listingId, bytes, clock.instant());
            });
            storage.uploadOriginal(PhotoKeys.incoming(listingId, photoId), original, "image/jpeg");
            return photos.complete(ownerId, listingId, photoId);
        } catch (Vips.VipsException e) {
            throw new PhotoRejectedException(PhotoRejection.PROCESSING_FAILED);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteRecursively(directory);
        }
    }

    private static boolean isHeif(byte[] head) {
        return head.length >= 12 && "ftyp".equals(new String(head, 4, 4, StandardCharsets.US_ASCII))
                && HEIF_BRANDS.contains(new String(head, 8, 4, StandardCharsets.US_ASCII));
    }

    private static void deleteRecursively(Path directory) {
        if (directory == null) {
            return;
        }
        try (var files = Files.walk(directory)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException e) {
            // Temporary files only
        }
    }
}
