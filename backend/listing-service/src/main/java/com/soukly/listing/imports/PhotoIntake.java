package com.soukly.listing.imports;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.soukly.listing.photo.ImportedPhotos;

/**
 * Copies the photos of an import (PRO-02) into its work directory: separate image files, or {@code .zip} archives of
 * them. Only the last segment of a name is kept (no path from the archive is ever used to write), each copy gets a
 * name of its own, sizes are counted on the bytes actually read (never on the sizes an archive declares), and the
 * number of entries and the total size are capped: a zip bomb or a path such as {@code ../../x} cannot escape or fill
 * the disk. Files that are not images (by their first bytes) are left out.
 */
final class PhotoIntake {

    /** A limit was crossed: the whole import is refused. */
    static final class RefusedException extends RuntimeException {

        private final String code;

        RefusedException(String code) {
            super("Import photos refused: " + code, null, false, false);
            this.code = code;
        }

        String code() {
            return code;
        }
    }

    private final Path directory;
    private final long maxPhotoBytes;
    private final long maxTotalBytes;
    private final int maxEntries;
    /** Lower-case name -> name of the copy. */
    private final Map<String, String> files = new LinkedHashMap<>();
    private long total;
    private int entries;

    PhotoIntake(Path directory, long maxPhotoBytes, long maxTotalBytes, int maxEntries) {
        this.directory = directory;
        this.maxPhotoBytes = maxPhotoBytes;
        this.maxTotalBytes = maxTotalBytes;
        this.maxEntries = maxEntries;
    }

    Map<String, String> files() {
        return files;
    }

    /** A file as sent: an image, or a zip archive of images. */
    void add(String name, InputStream in) throws IOException {
        String safe = baseName(name);
        if (safe.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            unzip(in);
        } else {
            copy(safe, in);
        }
    }

    private void unzip(InputStream in) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > maxEntries) {
                    throw new RefusedException("photos.too-many-files");
                }
                String safe = baseName(entry.getName());
                // Folders, hidden files and macOS resource forks
                if (entry.isDirectory() || safe.isEmpty() || safe.startsWith(".") || entry.getName().contains("__MACOSX")) {
                    continue;
                }
                // Archives inside archives are not opened
                if (!safe.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    copy(safe, zip);
                }
            }
        } catch (java.util.zip.ZipException e) {
            throw new RefusedException("photos.unreadable-zip");
        }
    }

    private void copy(String name, InputStream in) throws IOException {
        if (name.isEmpty()) {
            return;
        }
        String key = name.toLowerCase(Locale.ROOT);
        Path target = directory.resolve("photo-" + (files.size() + 1));
        byte[] head = new byte[ImportedPhotos.signatureLength()];
        long written = 0;
        try (OutputStream out = Files.newOutputStream(target)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (written < head.length) {
                    System.arraycopy(buffer, 0, head, (int) written, (int) Math.min(read, head.length - written));
                }
                written += read;
                total += read;
                if (written > maxPhotoBytes) {
                    out.close();
                    Files.deleteIfExists(target);
                    throw new RefusedException("photo.too-large:" + name);
                }
                if (total > maxTotalBytes) {
                    out.close();
                    Files.deleteIfExists(target);
                    throw new RefusedException("photos.too-large");
                }
                out.write(buffer, 0, read);
            }
        }
        if (!ImportedPhotos.isImage(head) || files.containsKey(key)) {
            // Not an image, or the same name twice: the first one is kept
            Files.deleteIfExists(target);
            return;
        }
        files.put(key, target.getFileName().toString());
    }

    /** The name after the last {@code /} or {@code \}, without control characters. */
    static String baseName(String name) {
        if (name == null) {
            return "";
        }
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        return base.equals("..") || base.equals(".") ? "" : base;
    }
}
