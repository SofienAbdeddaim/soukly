package com.soukly.listing.imports;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Limits of the bulk import (PRO-02), bound from {@code soukly.listing.imports}.
 *
 * @param maxRows        lines of one spreadsheet, every sheet together
 * @param maxSheetSize   of the spreadsheet file
 * @param maxPhotoSize   of each photo as sent
 * @param maxPhotosSize  of every photo of an import together, archives unpacked
 * @param maxZipEntries  entries of the archives of one import
 * @param workDirectory  where the copies of the photos wait for their drafts
 * @param filesTtl       copies older than this are deleted
 * @param workers        rows turned into drafts at the same time
 * @param maxUploadSize  of one import request, spreadsheet and photos together: the only endpoint of the service
 *                       that takes more than {@code spring.servlet.multipart.max-request-size}
 * @param maxUploads     import requests read at the same time, every account together
 */
@ConfigurationProperties("soukly.listing.imports")
public record ImportProperties(@DefaultValue("300") int maxRows, @DefaultValue("10MB") DataSize maxSheetSize,
        @DefaultValue("15MB") DataSize maxPhotoSize, @DefaultValue("600MB") DataSize maxPhotosSize,
        @DefaultValue("6000") int maxZipEntries, Path workDirectory, @DefaultValue("24h") Duration filesTtl,
        @DefaultValue("2") int workers, @DefaultValue("612MB") DataSize maxUploadSize,
        @DefaultValue("2") int maxUploads) {
}
