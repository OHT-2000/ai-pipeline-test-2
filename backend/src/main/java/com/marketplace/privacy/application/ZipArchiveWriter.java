package com.marketplace.privacy.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the single-entry ZIP archive described by FR-1303 (discretion: archive JSON layout).
 */
public final class ZipArchiveWriter {

    private ZipArchiveWriter() {
    }

    /**
     * Wraps one UTF-8 entry in a ZIP archive.
     *
     * @param entryName entry name, for example {@code data.json}
     * @param content entry bytes
     * @return ZIP bytes
     */
    public static byte[] zip(String entryName, byte[] content) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(content);
            zip.closeEntry();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not build the export archive", ex);
        }
        return buffer.toByteArray();
    }
}
