package com.soukly.listing.imports;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.ParserConfigurationException;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

/**
 * Reads the lines of an import file (PRO-02) as text, without interpreting them: an {@code .xlsx} workbook as a
 * stream of XML events (Apache POI, never the whole workbook in memory), or a strict UTF-8 {@code .csv} file with
 * {@code ,} or {@code ;} between the cells. Numbers are read as Excel shows them. Formulas, macros and links are never
 * evaluated or followed.
 */
final class SheetReader {

    /** A sheet: its name and its lines, the first one being the headers. */
    record Sheet(String name, List<List<String>> lines) {
    }

    /** The file cannot be read, or has more lines than allowed. */
    static final class UnreadableFileException extends RuntimeException {

        private final String code;

        UnreadableFileException(String code) {
            super("Import file refused: " + code, null, false, false);
            this.code = code;
        }

        String code() {
            return code;
        }
    }

    private final int maxRows;

    /** @param maxRows lines under the headers, every sheet together */
    SheetReader(int maxRows) {
        this.maxRows = maxRows;
    }

    List<Sheet> read(Path file, String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".xlsx")) {
            return xlsx(file);
        }
        if (name.endsWith(".csv")) {
            return List.of(csv(file));
        }
        throw new UnreadableFileException("file.unsupported-format");
    }

    private List<Sheet> xlsx(Path file) {
        List<Sheet> sheets = new ArrayList<>();
        int[] rows = { 0 };
        try (OPCPackage pkg = OPCPackage.open(file.toFile(), PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            var strings = reader.getSharedStringsTable();
            var styles = reader.getStylesTable();
            XSSFReader.SheetIterator iterator = (XSSFReader.SheetIterator) reader.getSheetsData();
            while (iterator.hasNext()) {
                try (InputStream in = iterator.next()) {
                    List<List<String>> lines = new ArrayList<>();
                    XMLReader parser = XMLHelper.newXMLReader();
                    parser.setContentHandler(new XSSFSheetXMLHandler(styles, strings,
                            new Lines(lines, rows, maxRows), new DataFormatter(java.util.Locale.ROOT), false));
                    parser.parse(new InputSource(in));
                    sheets.add(new Sheet(iterator.getSheetName(), lines));
                }
            }
        } catch (TooManyRows e) {
            throw new UnreadableFileException("file.too-many-rows");
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException
                | RuntimeException e) {
            if (e instanceof UnreadableFileException unreadable) {
                throw unreadable;
            }
            throw new UnreadableFileException("file.unreadable");
        }
        return sheets;
    }

    private Sheet csv(Path file) {
        try {
            char delimiter = delimiter(file);
            var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            try (Reader reader = new BufferedReader(
                    new java.io.InputStreamReader(Files.newInputStream(file), decoder));
                    CSVParser parser = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setIgnoreEmptyLines(true)
                            .setTrim(true).get().parse(reader)) {
                List<List<String>> lines = new ArrayList<>();
                for (CSVRecord record : parser) {
                    if (lines.size() > maxRows) {
                        throw new UnreadableFileException("file.too-many-rows");
                    }
                    List<String> cells = new ArrayList<>(record.size());
                    record.forEach(cells::add);
                    lines.add(cells);
                }
                if (!lines.isEmpty() && !lines.get(0).isEmpty()) {
                    // UTF-8 byte order mark written by spreadsheet programs
                    lines.get(0).set(0, lines.get(0).get(0).replace("\uFEFF", ""));
                }
                return new Sheet("", lines);
            }
        } catch (CharacterCodingException e) {
            throw new UnreadableFileException("file.not-utf8");
        } catch (IOException | IllegalStateException | java.io.UncheckedIOException e) {
            throw new UnreadableFileException("file.unreadable");
        }
    }

    /** {@code ;} when the header line has more of them than commas (French spreadsheet programs). */
    private static char delimiter(Path file) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String header = reader.readLine();
            if (header == null) {
                return ',';
            }
            long semicolons = header.chars().filter(c -> c == ';').count();
            long commas = header.chars().filter(c -> c == ',').count();
            return semicolons > commas ? ';' : ',';
        }
    }

    private static final class TooManyRows extends RuntimeException {

        TooManyRows() {
            super(null, null, false, false);
        }
    }

    /** Collects the cells of a sheet line by line, empty cells kept in place. */
    private static final class Lines implements XSSFSheetXMLHandler.SheetContentsHandler {

        private final List<List<String>> lines;
        private final int[] rows;
        private final int maxRows;
        private List<String> current;

        Lines(List<List<String>> lines, int[] rows, int maxRows) {
            this.lines = lines;
            this.rows = rows;
            this.maxRows = maxRows;
        }

        @Override
        public void startRow(int rowNum) {
            current = new ArrayList<>();
        }

        @Override
        public void endRow(int rowNum) {
            if (current.stream().allMatch(String::isBlank)) {
                return;
            }
            // The first line of a sheet is its headers
            if (!lines.isEmpty() && ++rows[0] > maxRows) {
                throw new TooManyRows();
            }
            lines.add(current);
        }

        @Override
        public void cell(String reference, String value, Comment comment) {
            int column = reference == null ? current.size() : new CellReference(reference).getCol();
            while (current.size() < column) {
                current.add("");
            }
            current.add(value == null ? "" : value.strip());
        }
    }
}
