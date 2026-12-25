package com.soukly.listing.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Random;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.soukly.listing.seller.SellerPros;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestJwks;

/**
 * Upload limits of the bulk import (PRO-02), through the real server since MockMvc reads no multipart body: only
 * {@code POST /listings/imports} takes more than a few megabytes, only from a pro, and one import at a time per
 * account. Tomcat reads what is left of a refused body here (it closes the connection past 2 MB otherwise), so the
 * client always gets the answer.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "server.tomcat.max-swallow-size=20MB")
class ImportUploadLimitsTests extends IntegrationTest {

    private static final String BOUNDARY = "soukly-test-boundary";
    private static final String CSV = """
            Référence;Catégorie;Titre;Description;Prix (DT);Négociable (oui/non);Gouvernorat;Délégation;Photos
            BIG-1;Meubles;Grande armoire;Meuble en bois massif, très bon état, livraison possible à Sfax.;900;oui;\
            Sfax;Sfax Ville;big.jpg
            """;

    @LocalServerPort
    private int port;

    @Autowired
    private SellerPros pros;

    private final HttpClient http = HttpClient.newHttpClient();
    private UUID pro;

    @BeforeEach
    void pro() {
        pro = UUID.randomUUID();
        pros.apply(pro, "grand-" + pro.toString().substring(0, 8), "Grand Magasin", "SHOP", false, true, null,
                Instant.now());
    }

    @Test
    void anImportOfMoreThanTheServiceLimitIsReadForAPro() throws Exception {
        HttpResponse<String> response = post("/listings/imports", pro, body(
                part("file", "stock.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8)),
                part("photos", "photos.zip", "application/zip", storedZip("big.jpg", 8 * 1024 * 1024))));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
    }

    @Test
    void anyOtherUploadKeepsTheServiceLimit() throws Exception {
        HttpResponse<String> response = post("/listings/pro-logos", pro,
                body(part("file", "logo.png", "image/png", new byte[7 * 1024 * 1024])));
        assertThat(response.statusCode()).isEqualTo(413);
    }

    @Test
    void aNonProIsRefusedBeforeTheFilesAreRead() throws Exception {
        HttpResponse<String> response = post("/listings/imports", UUID.randomUUID(),
                body(part("file", "stock.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8))));
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains(":not-a-pro");
    }

    @Test
    void aSecondImportWaitsUntilTheFirstIsChecked() throws Exception {
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO listing_imports (id, owner_id, status, file_name, row_count, files, created_at, updated_at)
                VALUES (?, ?, 'PROCESSING', 'first.csv', 1, '{}', ?, ?)""", UUID.randomUUID(), pro, now, now);
        HttpResponse<String> response = post("/listings/imports", pro,
                body(part("file", "stock.csv", "text/csv", CSV.getBytes(StandardCharsets.UTF_8))));
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"code\":\"import.in-progress\"");
    }

    private HttpResponse<String> post(String path, UUID caller, byte[] body) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + TestJwks.token(caller))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static byte[] part(String name, String fileName, String type, byte[] content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\""
                + fileName + "\"\r\nContent-Type: " + type + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(content);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static byte[] body(byte[]... parts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part);
        }
        out.write(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    /** A zip whose single entry is stored, not compressed, so the request really is that large. */
    private static byte[] storedZip(String name, int size) throws IOException {
        byte[] content = new byte[size];
        new Random(42).nextBytes(content);
        CRC32 crc = new CRC32();
        crc.update(content);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            ZipEntry entry = new ZipEntry(name);
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(size);
            entry.setCrc(crc.getValue());
            zip.putNextEntry(entry);
            zip.write(content);
            zip.closeEntry();
        }
        return out.toByteArray();
    }
}
