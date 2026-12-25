package com.soukly.listing.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;


import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;

import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestGarage;
import com.soukly.listing.support.TestJwks;

import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.json.JsonMapper;

/** The logo of a pro (PRO-01): re-encoded as a 512 px square WebP without metadata, under the seller's prefix. */
class ProLogoApiTests extends IntegrationTest {

    @Autowired
    private S3Client s3;

    @Test
    void aJpegBecomesASquareWebpOfTheSeller() throws Exception {
        UUID seller = UUID.randomUUID();
        String body = mockMvc.perform(multipart("/listings/pro-logos")
                .file(new MockMultipartFile("file", "logo.jpg", "image/jpeg",
                        TestImages.jpegWithMetadata(900, 600, TestImages.ROTATE_90)))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String key = JsonMapper.builder().build().readTree(body).get("key").asString();
        assertThat(key).matches("listings/pro-logos/" + seller + "/[0-9a-f-]{36}\\.webp");
        assertThat(JsonMapper.builder().build().readTree(body).get("url").asString()).endsWith("/" + key);
        byte[] webp = s3.getObject(get -> get.bucket(TestGarage.BUCKET).key(key), ResponseTransformer.toBytes())
                .asByteArray();
        assertThat(new String(webp, 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WEBP");
        assertThat(TestImages.webpChunks(webp)).doesNotContain("EXIF", "XMP ", "ICCP");
    }

    @Test
    void aTinyImageIsRefused() throws Exception {
        mockMvc.perform(multipart("/listings/pro-logos")
                .file(new MockMultipartFile("file", "logo.png", "image/png", TestImages.png(64, 64)))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("photo.too-small"));
    }
}
