package com.soukly.listing.imports;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import com.soukly.listing.imports.ImportColumns.Column;
import com.soukly.listing.referential.AttributeType;
import com.soukly.listing.referential.CategoryFamily;
import com.soukly.listing.referential.EnumValue;
import com.soukly.listing.referential.Labels;

/**
 * The import templates (PRO-02): an {@code .xlsx} workbook with a sheet of instructions then one sheet per category
 * family (CAT-01), headers in the language asked, lists of choices where Excel allows them; or a UTF-8 {@code .csv}
 * file of one family. A template has no data and no formula.
 */
@Component
class ImportTemplates {

    /** Excel refuses a list of choices longer than this, separators included. */
    private static final int LIST_MAX = 255;
    private static final int LAST_ROW = 1000;

    private final ImportColumns columns;
    private final ImportProperties properties;

    ImportTemplates(ImportColumns columns, ImportProperties properties) {
        this.columns = columns;
        this.properties = properties;
    }

    byte[] xlsx(String lang) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle header = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.setWrapText(true);

            Sheet help = workbook.createSheet(WorkbookUtil.createSafeSheetName(text(lang, HELP_TITLE)));
            help.setRightToLeft("ar".equals(lang));
            help.setColumnWidth(0, 120 * 256);
            List<String> lines = new ArrayList<>(help(lang));
            for (int i = 0; i < lines.size(); i++) {
                help.createRow(i).createCell(0).setCellValue(lines.get(i));
            }
            help.getRow(0).getCell(0).setCellStyle(header);

            for (CategoryFamily family : columns.families()) {
                Sheet sheet = workbook.createSheet(WorkbookUtil.createSafeSheetName(label(family.label(), lang)));
                sheet.setRightToLeft("ar".equals(lang));
                Row row = sheet.createRow(0);
                List<Column> familyColumns = columns.of(family);
                DataValidationHelper validations = sheet.getDataValidationHelper();
                for (int i = 0; i < familyColumns.size(); i++) {
                    Column column = familyColumns.get(i);
                    var cell = row.createCell(i);
                    cell.setCellValue(column.label(lang));
                    cell.setCellStyle(header);
                    sheet.setColumnWidth(i, (ImportColumns.DESCRIPTION.equals(column.code()) ? 40 : 18) * 256);
                    List<String> choices = choices(column, family, lang);
                    String joined = String.join(",", choices);
                    if (!choices.isEmpty() && joined.length() <= LIST_MAX && choices.stream()
                            .noneMatch(choice -> choice.contains(",") || choice.contains("\""))) {
                        DataValidation validation = validations.createValidation(
                                validations.createExplicitListConstraint(choices.toArray(String[]::new)),
                                new CellRangeAddressList(1, LAST_ROW, i, i));
                        // A value typed by hand stays possible (codes, other languages): only a warning
                        validation.setErrorStyle(DataValidation.ErrorStyle.WARNING);
                        validation.setShowErrorBox(false);
                        sheet.addValidationData(validation);
                    }
                }
                sheet.createFreezePane(0, 1);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** UTF-8 with a byte order mark (for Excel), {@code ;} between the cells except in English. */
    byte[] csv(String lang, CategoryFamily family) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            out.write(new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF });
            StringBuilder text = new StringBuilder();
            try (CSVPrinter printer = new CSVPrinter(text,
                    CSVFormat.DEFAULT.builder().setDelimiter("en".equals(lang) ? ',' : ';').get())) {
                printer.printRecord(columns.of(family).stream().map(column -> column.label(lang)).toList());
            }
            out.write(text.toString().getBytes(StandardCharsets.UTF_8));
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> choices(Column column, CategoryFamily family, String lang) {
        if (ImportColumns.CATEGORY.equals(column.code())) {
            return family.subcategories().stream().map(s -> label(s.label(), lang)).toList();
        }
        if (ImportColumns.NEGOTIABLE.equals(column.code())) {
            return yesNo(lang);
        }
        if (column.attribute() == null) {
            return List.of();
        }
        if (column.attribute().type() == AttributeType.BOOLEAN) {
            return yesNo(lang);
        }
        if (column.attribute().type() == AttributeType.ENUM) {
            return column.attribute().values().stream().map(EnumValue::label).map(l -> label(l, lang)).toList();
        }
        return List.of();
    }

    private static List<String> yesNo(String lang) {
        return switch (lang) {
            case "ar" -> List.of("نعم", "لا");
            case "en" -> List.of("yes", "no");
            default -> List.of("oui", "non");
        };
    }

    private List<String> help(String lang) {
        String photos = properties.maxPhotoSize().toMegabytes() + "";
        return switch (lang) {
            case "ar" -> List.of(
                    "كيفية ملء هذا الملف",
                    "ورقة لكل عائلة أصناف. سطر لكل إعلان تحت العناوين، " + properties.maxRows() + " سطر كحد أقصى.",
                    "المرجع: مرجعك الخاص، فريد في الملف. إعادة استيراد نفس المرجع تُحدّث الإعلان.",
                    "السعر بالدينار، دون مليمات. اتركه فارغًا للسعر عند الطلب حين يسمح الصنف بذلك.",
                    "الولاية والمعتمدية: الاسم بالعربية أو بالفرنسية.",
                    "الصور: أسماء الملفات مفصولة بـ ; وأرسل الصور (JPEG أو PNG أو WebP أو HEIC، " + photos
                            + " ميغابايت كحد أقصى لكل صورة) مع الملف أو في ملف zip.",
                    "لا تضع روابط ولا معطيات شخصية لأشخاص آخرين في النصوص.");
            case "en" -> List.of(
                    "How to fill this file",
                    "One sheet per category family. One line per listing under the headers, at most "
                            + properties.maxRows() + " lines.",
                    "Reference: your own reference, unique in the file. Importing the same reference again updates "
                            + "the listing.",
                    "Price in whole dinars, no millimes. Leave it empty for a price on request where the category "
                            + "allows it.",
                    "Governorate and delegation: their name in French or Arabic.",
                    "Photos: file names separated by ; and send the photos (JPEG, PNG, WebP or HEIC, at most "
                            + photos + " MB each) with the file, or in a zip archive.",
                    "No links and no personal data of other people in the texts.");
            default -> List.of(
                    "Comment remplir ce fichier",
                    "Une feuille par famille de catégories. Une ligne par annonce sous les en-têtes, "
                            + properties.maxRows() + " lignes au plus.",
                    "Référence : votre propre référence, unique dans le fichier. Importer à nouveau la même "
                            + "référence met l'annonce à jour.",
                    "Prix en dinars entiers, sans millimes. Laissez-le vide pour un prix sur demande quand la "
                            + "catégorie le permet.",
                    "Gouvernorat et délégation : leur nom en français ou en arabe.",
                    "Photos : noms des fichiers séparés par ; et envoyez les photos (JPEG, PNG, WebP ou HEIC, "
                            + photos + " Mo au plus chacune) avec le fichier, ou dans une archive zip.",
                    "Pas de liens ni de données personnelles d'autres personnes dans les textes.");
        };
    }

    private static final Labels HELP_TITLE = new Labels("Mode d'emploi", "طريقة الاستعمال", "How to");

    private static String text(String lang, Labels labels) {
        return label(labels, lang);
    }

    static String label(Labels labels, String lang) {
        return switch (lang) {
            case "ar" -> labels.ar();
            case "en" -> labels.en();
            default -> labels.fr();
        };
    }
}
