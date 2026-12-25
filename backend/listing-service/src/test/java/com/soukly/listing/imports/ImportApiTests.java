package com.soukly.listing.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;
import com.soukly.listing.seller.SellerPros;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestJwks;

/**
 * Bulk import of a pro's stock (PRO-02), with the real database, storage and libvips: the checks of every row
 * before anything is made, the drafts and their photos, a re-import, the fixes, the publication, and the files that
 * must be refused.
 */
class ImportApiTests extends IntegrationTest {

    private static final List<String> HEADERS = List.of("Référence", "Catégorie", "Titre", "Description", "Prix (DT)",
            "Négociable (oui/non)", "Gouvernorat", "Délégation", "Photos (fichiers séparés par ;)");
    private static final String DESCRIPTION = "Meuble en bois massif, très bon état, livraison possible à Sfax.";

    @Autowired
    private SellerPros pros;

    @Autowired
    private ImportProperties properties;

    private UUID pro;

    @BeforeEach
    void pro() {
        pro = UUID.randomUUID();
        pros.apply(pro, "meubles-" + pro.toString().substring(0, 8), "Meubles Sfax", "SHOP", false, true, null,
                Instant.now());
    }

    @Test
    void aNonProIsRefused() throws Exception {
        mockMvc.perform(multipart("/listings/imports").file(xlsx(List.of(line("A1", "Table basse", "250", "p.jpg"))))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(UUID.randomUUID())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value(org.hamcrest.Matchers.endsWith(":not-a-pro")));
    }

    @Test
    void threeHundredRowsAreCheckedThenBecomeDraftsWithTheirPhotos() throws Exception {
        List<List<String>> lines = new ArrayList<>();
        for (int i = 1; i <= 300; i++) {
            String price = i == 6 ? "1500.500" : String.valueOf(100 + i);
            String photo = i == 8 ? "absent.jpg" : "salon.JPG";
            lines.add(line("REF-" + i, "Table en chêne n° " + i, price, photo));
        }
        long started = System.nanoTime();
        String created = upload(xlsx(lines), zip("photos.zip", List.of(new Entry("photos/salon.jpg", jpeg(800, 600)))));
        assertThat(JsonPath.<Integer>read(created, "$.summary.rowCount")).isEqualTo(300);
        // The lines under the headers start at 2: line 7 and line 9 of the sheet
        assertThat(JsonPath.<List<String>>read(created, "$.rows[?(@.rowNumber == 7)].errors[0].code"))
                .containsExactly("price.whole-dinars");
        assertThat(JsonPath.<List<String>>read(created, "$.rows[?(@.rowNumber == 9)].errors[0].code"))
                .containsExactly("photo.not-found");
        assertThat(JsonPath.<List<String>>read(created, "$.rows[?(@.rowNumber == 9)].errors[0].value"))
                .containsExactly("absent.jpg");

        String done = ready(JsonPath.read(created, "$.summary.id"));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMinutes(5));
        assertThat(JsonPath.<Integer>read(done, "$.summary.createdCount")).isEqualTo(298);
        assertThat(JsonPath.<Integer>read(done, "$.summary.errorCount")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(done, "$.summary.publishable")).isEqualTo(298);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM listings l WHERE owner_id = ? AND status = 'DRAFT' AND external_ref LIKE 'REF-%'
                AND (SELECT count(*) FROM listing_photos p WHERE p.listing_id = l.id AND p.status = 'READY') = 1""",
                Integer.class, pro)).isEqualTo(298);
        assertThat(jdbc.queryForObject("SELECT delegation_code FROM listings WHERE owner_id = ? AND external_ref = ?",
                String.class, pro, "REF-3")).isEqualTo("sfax.sfax-ville");
    }

    @Test
    void theSameRefUpdatesTheListingAndRowsCanBeFixedSkippedAndPublished() throws Exception {
        String first = ready(JsonPath.read(upload(xlsx(List.of(line("C-1", "Commode ancienne", "400", "a.png"),
                line("C-2", "Chaise paillée", "1 500,500", "a.png"))), photo("a.png", png(900, 700))),
                "$.summary.id"));
        String importId = JsonPath.read(first, "$.summary.id");
        assertThat(JsonPath.<Integer>read(first, "$.summary.createdCount")).isEqualTo(1);
        UUID listing = UUID.fromString(JsonPath.<List<String>>read(first, "$.rows[?(@.ref == 'C-1')].listingId").get(0));

        // Fix the price of the second row: it gets its draft at once
        String fixed = mockMvc.perform(put("/listings/imports/" + importId + "/rows/home/3")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cells": {"ref": "C-2", "category": "Meubles", "title": "Chaise paillée",
                          "description": "%s", "price": "150", "governorate": "صفاقس",
                          "delegation": "صفاقس المدينة", "photos": "a.png"}}""".formatted(DESCRIPTION)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(fixed, "$.rows[?(@.ref == 'C-2')].status")).containsExactly("CREATED");

        mockMvc.perform(post("/listings/imports/" + importId + "/publish")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro))
                .contentType(MediaType.APPLICATION_JSON).content("{\"shareTo\": []}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(2))
                .andExpect(jsonPath("$.failed").value(0));
        assertThat(jdbc.queryForObject("SELECT status FROM listings WHERE id = ?", String.class, listing))
                .isEqualTo("PUBLISHED");

        // A new file with the same ref: the published listing is changed, not posted again, nothing new is created
        String second = ready(JsonPath.read(upload(xlsx(List.of(line("C-1", "Commode ancienne en noyer", "380",
                "a.png"))), photo("a.png", png(900, 700))), "$.summary.id"));
        assertThat(JsonPath.<Integer>read(second, "$.summary.updatedCount")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(second, "$.summary.createdCount")).isEqualTo(0);
        assertThat(jdbc.queryForMap("SELECT title, price_tnd, status FROM listings WHERE id = ?", listing))
                .containsEntry("title", "Commode ancienne en noyer").containsEntry("price_tnd", 380L)
                .containsEntry("status", "PUBLISHED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listings WHERE owner_id = ? AND status <> 'DELETED'",
                Integer.class, pro)).isEqualTo(2);
    }

    @Test
    void aRowLikeAnotherListingIsFlaggedAndARowCanBeSkipped() throws Exception {
        String first = ready(JsonPath.read(upload(xlsx(List.of(line("D-1", "Armoire trois portes", "900", "a.jpg"))),
                photo("a.jpg", jpeg(800, 600))), "$.summary.id"));
        assertThat(JsonPath.<Integer>read(first, "$.summary.createdCount")).isEqualTo(1);

        String second = upload(xlsx(List.of(line("D-9", "Armoire trois portes", "900", "a.jpg"),
                line("D-10", "Buffet", "x", "a.jpg"))), photo("a.jpg", jpeg(800, 600)));
        assertThat(JsonPath.<List<String>>read(second, "$.rows[?(@.ref == 'D-9')].warnings[0].code"))
                .containsExactly("row.duplicate");
        String id = JsonPath.read(second, "$.summary.id");
        ready(id);
        mockMvc.perform(put("/listings/imports/" + id + "/rows/home/3/skipped")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.skippedCount").value(1))
                .andExpect(jsonPath("$.summary.errorCount").value(0));
    }

    @Test
    void aHeicPhotoAndACsvFileWithArabicPlaceNamesAreAccepted() throws Exception {
        String csv = "\uFEFFRéférence;Catégorie;Titre;Description;Prix (DT);Gouvernorat;Délégation;Photos\n"
                + "H-1;Meubles;Lit double avec sommier;" + DESCRIPTION + ";650;صفاقس;صفاقس المدينة;IMG_0001.HEIC\n";
        byte[] heic;
        try (InputStream in = getClass().getResourceAsStream("/imports/sample.heic")) {
            heic = in.readAllBytes();
        }
        String done = ready(JsonPath.read(upload(new MockMultipartFile("file", "stock.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8)), photo("IMG_0001.HEIC", heic)), "$.summary.id"));
        assertThat(JsonPath.<Integer>read(done, "$.summary.createdCount")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM listing_photos p JOIN listings l ON l.id = p.listing_id
                WHERE l.owner_id = ? AND p.status = 'READY'""", Integer.class, pro)).isEqualTo(1);
    }

    @Test
    void aZipBombIsRefused() throws Exception {
        // 20 MB of zeros, a few kilobytes once compressed: refused on the bytes actually read
        byte[] zeros = new byte[20 * 1024 * 1024];
        mockMvc.perform(multipart("/listings/imports").file(xlsx(List.of(line("Z-1", "Table basse", "250", "b.jpg"))))
                .file(zip("photos.zip", List.of(new Entry("b.jpg", zeros))))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("photo.too-large"))
                .andExpect(jsonPath("$.value").value("b.jpg"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_imports WHERE owner_id = ?", Integer.class, pro))
                .isZero();
    }

    @Test
    void aPathInTheZipNeverLeavesTheWorkDirectory() throws Exception {
        String evil = "evil-" + UUID.randomUUID() + ".jpg";
        String done = ready(JsonPath.read(upload(xlsx(List.of(line("P-1", "Table de nuit", "120", evil))),
                zip("photos.zip", List.of(new Entry("../../../../" + evil, jpeg(800, 600))))), "$.summary.id"));
        assertThat(JsonPath.<Integer>read(done, "$.summary.createdCount")).isEqualTo(1);
        assertThat(namesUnder(properties.workDirectory().getParent(), 4)).doesNotContain(evil);
    }

    /** File names up to {@code depth} levels below {@code root}, skipping what this user may not read (CI runners). */
    private static List<String> namesUnder(Path root, int depth) throws IOException {
        List<String> names = new ArrayList<>();
        Files.walkFileTree(root, Set.of(), depth, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                names.add(file.getFileName().toString());
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException failure) {
                return FileVisitResult.CONTINUE;
            }
        });
        return names;
    }

    @Test
    void moreThanThreeHundredRowsAreRefused() throws Exception {
        List<List<String>> lines = new ArrayList<>();
        for (int i = 1; i <= 301; i++) {
            lines.add(line("R-" + i, "Tabouret n° " + i, "30", "a.jpg"));
        }
        mockMvc.perform(multipart("/listings/imports").file(xlsx(lines))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("file.too-many-rows"));
    }

    @Test
    void theTemplateIsReadBackWithItsHeaders() throws Exception {
        byte[] template = mockMvc.perform(get("/listings/imports/template?format=xlsx&lang=ar")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        Path file = Files.createTempFile("template", ".xlsx");
        try {
            Files.write(file, template);
            List<SheetReader.Sheet> sheets = new SheetReader(300).read(file, "template.xlsx");
            // The instructions, then one sheet per family whose headers are all recognized
            assertThat(sheets).hasSize(11);
            SheetReader.Sheet home = sheets.stream().filter(sheet -> sheet.name().equals("المنزل")).findFirst()
                    .orElseThrow();
            assertThat(home.lines().get(0)).startsWith("المرجع", "الصنف", "العنوان");
        } finally {
            Files.deleteIfExists(file);
        }
        mockMvc.perform(get("/listings/imports/template?format=csv&lang=fr&family=vehicles")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .startsWith("\uFEFFRéférence;Catégorie;Titre").contains("Kilométrage"));
    }

    private String upload(MockMultipartFile file, MockMultipartFile... photos) throws Exception {
        var request = multipart("/listings/imports").file(file);
        for (MockMultipartFile photo : photos) {
            request.file(photo);
        }
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** Polls the import until its drafts are made. */
    private String ready(String id) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofMinutes(5));
        while (true) {
            String body = mockMvc.perform(get("/listings/imports/" + id)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(pro)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            if (!"PROCESSING".equals(JsonPath.read(body, "$.summary.status"))) {
                return body;
            }
            assertThat(Instant.now()).isBefore(deadline);
            Thread.sleep(200);
        }
    }

    private static List<String> line(String ref, String title, String price, String photos) {
        return List.of(ref, "Meubles", title, DESCRIPTION, price, "oui", "Sfax", "Sfax Ville", photos);
    }

    private static MockMultipartFile xlsx(List<List<String>> lines) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Maison");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.size(); i++) {
                header.createCell(i).setCellValue(HEADERS.get(i));
            }
            for (int r = 0; r < lines.size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<String> cells = lines.get(r);
                for (int i = 0; i < cells.size(); i++) {
                    if (i == 4 && cells.get(i).matches("\\d+")) {
                        // A number cell, as Excel stores a price typed by hand
                        row.createCell(i).setCellValue(Double.parseDouble(cells.get(i)));
                    } else {
                        row.createCell(i).setCellValue(cells.get(i));
                    }
                }
            }
            workbook.write(out);
            return new MockMultipartFile("file", "stock.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }

    private record Entry(String name, byte[] bytes) {
    }

    private static MockMultipartFile zip(String name, List<Entry> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Entry entry : entries) {
                zip.putNextEntry(new ZipEntry(entry.name()));
                zip.write(entry.bytes());
                zip.closeEntry();
            }
        }
        return new MockMultipartFile("photos", name, "application/zip", out.toByteArray());
    }

    private static MockMultipartFile photo(String name, byte[] bytes) {
        return new MockMultipartFile("photos", name, "application/octet-stream", bytes);
    }

    private static byte[] jpeg(int width, int height) throws IOException {
        return encode(width, height, "jpg");
    }

    private static byte[] png(int width, int height) throws IOException {
        return encode(width, height, "png");
    }

    private static byte[] encode(int width, int height, String format) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0xc2, 0x5b, 0x3a));
        graphics.fillRect(0, 0, width, height);
        graphics.setColor(new Color(0x2e, 0x3a, 0x87));
        graphics.fillOval(width / 4, height / 4, width / 2, height / 2);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }
}
