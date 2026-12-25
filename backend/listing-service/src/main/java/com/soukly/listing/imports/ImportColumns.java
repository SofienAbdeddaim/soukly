package com.soukly.listing.imports;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.soukly.listing.referential.Attribute;
import com.soukly.listing.referential.CategoryFamily;
import com.soukly.listing.referential.Labels;
import com.soukly.listing.referential.ReferentialService;
import com.soukly.listing.referential.Subcategory;

/**
 * Columns of the import template (PRO-02): the common ones, then the attributes of the category family (CAT-01), each
 * with its header in fr, ar and en. A header is recognized in any of the three languages or by its code, so a pro can
 * fill a template downloaded in another language.
 */
@Component
class ImportColumns {

    static final String REF = "ref";
    static final String CATEGORY = "category";
    static final String TITLE = "title";
    static final String DESCRIPTION = "description";
    static final String PRICE = "price";
    static final String NEGOTIABLE = "negotiable";
    static final String GOVERNORATE = "governorate";
    static final String DELEGATION = "delegation";
    static final String PHOTOS = "photos";
    static final String ATTRIBUTE_PREFIX = "attr.";

    private static final List<Column> COMMON = List.of(
            new Column(REF, new Labels("Référence", "المرجع", "Reference"), null),
            new Column(CATEGORY, new Labels("Catégorie", "الصنف", "Category"), null),
            new Column(TITLE, new Labels("Titre", "العنوان", "Title"), null),
            new Column(DESCRIPTION, new Labels("Description", "الوصف", "Description"), null),
            new Column(PRICE, new Labels("Prix (DT)", "السعر (د.ت)", "Price (TND)"), null),
            new Column(NEGOTIABLE, new Labels("Négociable (oui/non)", "قابل للتفاوض (نعم/لا)", "Negotiable (yes/no)"),
                    null),
            new Column(GOVERNORATE, new Labels("Gouvernorat", "الولاية", "Governorate"), null),
            new Column(DELEGATION, new Labels("Délégation", "المعتمدية", "Delegation"), null),
            new Column(PHOTOS, new Labels("Photos (fichiers séparés par ;)", "الصور (أسماء الملفات مفصولة بـ ;)",
                    "Photos (file names separated by ;)"), null));

    private final ReferentialService referentials;

    ImportColumns(ReferentialService referentials) {
        this.referentials = referentials;
    }

    /** A column; {@code attribute} for the columns of the family's attributes. */
    record Column(String code, Labels label, Attribute attribute) {

        String label(String lang) {
            return switch (lang) {
                case "ar" -> label.ar();
                case "en" -> label.en();
                default -> label.fr();
            };
        }
    }

    List<CategoryFamily> families() {
        return referentials.categories();
    }

    Optional<CategoryFamily> family(String code) {
        return families().stream().filter(family -> family.code().equals(code)).findFirst();
    }

    /** Columns of a family: the common ones, then every attribute of its subcategories, once each. */
    List<Column> of(CategoryFamily family) {
        Map<String, Column> attributes = new LinkedHashMap<>();
        for (Subcategory subcategory : family.subcategories()) {
            for (Attribute attribute : referentials.attributesOf(subcategory.code())) {
                attributes.putIfAbsent(attribute.code(),
                        new Column(ATTRIBUTE_PREFIX + attribute.code(), attribute.label(), attribute));
            }
        }
        List<Column> columns = new ArrayList<>(COMMON);
        columns.addAll(attributes.values());
        return columns;
    }

    /** Columns of every family, for a sheet that does not name its family (a CSV file). */
    List<Column> all() {
        Map<String, Column> columns = new LinkedHashMap<>();
        for (CategoryFamily family : families()) {
            for (Column column : of(family)) {
                columns.putIfAbsent(column.code(), column);
            }
        }
        return List.copyOf(columns.values());
    }

    /** The family whose name a sheet carries, in any language or by its code. */
    Optional<CategoryFamily> familyOfSheet(String sheetName) {
        String key = Names.key(sheetName);
        return families().stream()
                .filter(family -> key.equals(Names.key(family.code())) || key.equals(Names.key(family.label().fr()))
                        || key.equals(Names.key(family.label().ar())) || key.equals(Names.key(family.label().en())))
                .findFirst();
    }

    /** Recognizes the headers of a sheet: index of the cell -> column. Unknown headers are left out. */
    static Map<Integer, Column> headers(List<String> cells, List<Column> columns) {
        Map<String, Column> byKey = new HashMap<>();
        for (Column column : columns) {
            byKey.putIfAbsent(Names.key(column.code()), column);
            if (column.attribute() != null) {
                byKey.putIfAbsent(Names.key(column.attribute().code()), column);
            }
            byKey.putIfAbsent(Names.key(column.label().fr()), column);
            byKey.putIfAbsent(Names.key(column.label().ar()), column);
            byKey.putIfAbsent(Names.key(column.label().en()), column);
        }
        Map<Integer, Column> found = new LinkedHashMap<>();
        for (int i = 0; i < cells.size(); i++) {
            Column column = byKey.get(Names.key(cells.get(i)));
            if (column != null && !found.containsValue(column)) {
                found.put(i, column);
            }
        }
        return found;
    }
}
