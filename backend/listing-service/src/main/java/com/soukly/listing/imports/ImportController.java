package com.soukly.listing.imports;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.soukly.listing.imports.ImportViews.Detail;
import com.soukly.listing.imports.ImportViews.Page;
import com.soukly.listing.imports.ImportViews.Published;
import com.soukly.listing.referential.CategoryFamily;

/**
 * Bulk import of a pro's stock (PRO-02), under {@code /api/listings/imports} through the gateway:
 * <ul>
 * <li>{@code GET /template?format=xlsx|csv&lang=fr|ar|en[&family=]}: the template</li>
 * <li>{@code POST} (multipart {@code file} and {@code photos}): reads and checks the file, 201 with the import</li>
 * <li>{@code GET}: "My imports"; {@code GET /{id}}: an import and its rows (polled while PROCESSING)</li>
 * <li>{@code PUT /{id}/rows/{sheet}/{row}} {@code {"cells": {...}}}: fixes a row</li>
 * <li>{@code PUT|DELETE /{id}/rows/{sheet}/{row}/skipped}: skips a row or takes it back</li>
 * <li>{@code POST /{id}/publish} {@code {"shareTo": [...], "houseShare": true}}: publishes the drafts</li>
 * </ul>
 */
@RestController
class ImportController {

    private static final Set<String> LANGS = Set.of("fr", "ar", "en");
    private static final MediaType XLSX = MediaType
            .parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ImportService imports;
    private final ImportTemplates templates;
    private final ImportColumns columns;

    ImportController(ImportService imports, ImportTemplates templates, ImportColumns columns) {
        this.imports = imports;
        this.templates = templates;
        this.columns = columns;
    }

    record FixRequest(Map<String, String> cells) {
    }

    record PublishRequest(List<String> shareTo, Boolean houseShare) {
    }

    @GetMapping("/listings/imports/template")
    ResponseEntity<byte[]> template(@RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(defaultValue = "fr") String lang, @RequestParam(required = false) String family) {
        String language = LANGS.contains(lang) ? lang : "fr";
        if ("csv".equals(format)) {
            CategoryFamily chosen = (family == null ? columns.families().stream().findFirst()
                    : columns.family(family)).orElseThrow(ImportNotFoundException::new);
            return file(templates.csv(language, chosen), new MediaType("text", "csv", StandardCharsets.UTF_8),
                    "soukly-import-" + chosen.code() + "-" + language + ".csv");
        }
        if (!"xlsx".equals(format)) {
            throw new ImportRefusedException("file.unsupported-format");
        }
        return file(templates.xlsx(language), XLSX, "soukly-import-" + language + ".xlsx");
    }

    @PostMapping(path = "/listings/imports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Detail> start(@AuthenticationPrincipal Jwt jwt,
            @RequestPart(name = "file", required = false) MultipartFile file,
            @RequestPart(name = "photos", required = false) List<MultipartFile> photos) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(imports.start(owner(jwt), file, photos));
    }

    @GetMapping("/listings/imports")
    ResponseEntity<Page> list(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Page(imports.list(owner(jwt))));
    }

    @GetMapping("/listings/imports/{id}")
    ResponseEntity<Detail> detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(imports.detail(owner(jwt), id));
    }

    @PutMapping("/listings/imports/{id}/rows/{sheet}/{row}")
    ResponseEntity<Detail> fix(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable String sheet,
            @PathVariable int row, @RequestBody FixRequest body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                imports.fix(owner(jwt), id, sheet, row, body.cells() == null ? Map.of() : body.cells()));
    }

    @PutMapping("/listings/imports/{id}/rows/{sheet}/{row}/skipped")
    ResponseEntity<Detail> skip(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable String sheet,
            @PathVariable int row) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(imports.skip(owner(jwt), id, sheet, row, true));
    }

    @DeleteMapping("/listings/imports/{id}/rows/{sheet}/{row}/skipped")
    ResponseEntity<Detail> unskip(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @PathVariable String sheet, @PathVariable int row) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(imports.skip(owner(jwt), id, sheet, row, false));
    }

    @PostMapping("/listings/imports/{id}/publish")
    ResponseEntity<Published> publish(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestBody PublishRequest body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(imports.publish(owner(jwt), id, body.shareTo(), body.houseShare()));
    }

    private static UUID owner(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static ResponseEntity<byte[]> file(byte[] body, MediaType type, String name) {
        return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(body);
    }
}
