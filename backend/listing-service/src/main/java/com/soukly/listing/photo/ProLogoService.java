package com.soukly.listing.photo;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Logos of the pro sellers (PRO-01): the uploaded file is checked like a listing photo (signature, size, pixels),
 * then re-encoded by libvips as a 512 px square WebP, centre-cropped, without any metadata, under
 * {@code listings/pro-logos/{sellerId}/{logoId}.webp}. Nothing of the original is kept; SVG is never accepted. The
 * key is then saved in the pro profile of user-service, which accepts only a key of the same account.
 */
@Service
public class ProLogoService {

    private static final Logger log = LoggerFactory.getLogger(ProLogoService.class);

    static final int SIDE = 512;
    static final int MIN_SIDE = 128;
    static final String PREFIX = PhotoKeys.PUBLIC_PREFIX + "pro-logos/";

    private final PhotoStorage storage;
    private final Vips vips;
    private final PhotoProperties properties;
    private final PhotoUrls urls;

    ProLogoService(PhotoStorage storage, Vips vips, PhotoProperties properties, PhotoUrls urls) {
        this.storage = storage;
        this.vips = vips;
        this.properties = properties;
        this.urls = urls;
    }

    /** @throws PhotoRejectedException the file cannot become a logo */
    public Logo upload(UUID sellerId, MultipartFile file) {
        Instant deadline = Instant.now().plus(properties.conversionTimeout());
        if (file == null || file.isEmpty()) {
            throw new PhotoRejectedException(PhotoRejection.NOT_UPLOADED);
        }
        if (file.getSize() > properties.maxSize().toBytes()) {
            throw new PhotoRejectedException(PhotoRejection.TOO_LARGE);
        }
        Path directory = null;
        try {
            directory = Files.createTempDirectory("soukly-logo-");
            Path original = directory.resolve("original");
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, original);
            }
            ImageFormat format;
            try (InputStream in = Files.newInputStream(original)) {
                format = ImageFormat.detect(in.readNBytes(ImageFormat.SIGNATURE_LENGTH))
                        .orElseThrow(() -> new PhotoRejectedException(PhotoRejection.UNSUPPORTED_FORMAT));
            }
            Path source = Files.move(original, directory.resolve("original." + format.extension()));
            Vips.Dimensions dimensions = vips.dimensions(source, deadline);
            if (dimensions.pixels() > properties.maxPixels()) {
                throw new PhotoRejectedException(PhotoRejection.TOO_MANY_PIXELS);
            }
            if (dimensions.shortSide() < MIN_SIDE) {
                throw new PhotoRejectedException(PhotoRejection.TOO_SMALL);
            }
            Path logo = directory.resolve("logo.webp");
            vips.square(source, logo, SIDE, deadline);
            String key = PREFIX + sellerId + "/" + UUID.randomUUID() + ".webp";
            storage.uploadWebp(key, logo);
            log.info("Logo of seller {} stored", sellerId);
            return new Logo(key, urls.of(key));
        } catch (Vips.VipsException e) {
            log.warn("Logo of seller {} not converted: {}", sellerId, e.getMessage());
            throw new PhotoRejectedException(PhotoRejection.PROCESSING_FAILED);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            deleteRecursively(directory);
        }
    }

    private static void deleteRecursively(Path directory) {
        if (directory == null) {
            return;
        }
        try (Stream<Path> files = Files.walk(directory)) {
            files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
        } catch (IOException e) {
            log.warn("Temporary directory {} not deleted", directory);
        }
    }

    /** @param key to save as {@code logoKey} in the pro profile */
    public record Logo(String key, URI url) {
    }
}
