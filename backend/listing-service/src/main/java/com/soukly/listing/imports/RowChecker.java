package com.soukly.listing.imports;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.soukly.listing.imports.ImportColumns.Column;
import com.soukly.listing.listing.FieldError;
import com.soukly.listing.listing.ImportedListings;
import com.soukly.listing.photo.PhotoProperties;
import com.soukly.listing.referential.Attribute;
import com.soukly.listing.referential.CategoryFamily;
import com.soukly.listing.referential.Delegation;
import com.soukly.listing.referential.EnumValue;
import com.soukly.listing.referential.Governorate;
import com.soukly.listing.referential.Labels;
import com.soukly.listing.referential.ReferentialService;
import com.soukly.listing.referential.Subcategory;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns the cells of an import row into the body of a draft and checks it with the rules of the publish form
 * (ANN-01, ANN-04), before anything is created (PRO-02). Names are accepted for the category, the places and the
 * choices, in French, Arabic or English, as well as the codes of CAT-01; the price is in whole dinars; every photo
 * file named must have been sent.
 */
@Component
class RowChecker {

    static final int REF_MAX = 64;
    private static final Pattern WHOLE = Pattern.compile("^\\d{1,12}$");
    /** "1500.0" or "1 500,00": an integer written with zeros after the separator. */
    private static final Pattern DECIMAL = Pattern.compile("^(\\d{1,12})[.,](\\d+)$");
    private static final Set<String> YES = Set.of("oui", "yes", "true", "1", "x", "نعم", "vrai");
    private static final Set<String> NO = Set.of("non", "no", "false", "0", "لا", "faux");

    private final ReferentialService referentials;
    private final ImportedListings listings;
    private final PhotoProperties photoProperties;
    private final JsonMapper json;

    RowChecker(ReferentialService referentials, ImportedListings listings, PhotoProperties photoProperties,
            JsonMapper json) {
        this.referentials = referentials;
        this.listings = listings;
        this.photoProperties = photoProperties;
        this.json = json;
    }

    /**
     * The checked row.
     *
     * @param body   creation body of the draft (only meaningful without errors)
     * @param photos file names, in the order of the cell
     */
    record Checked(String ref, ObjectNode body, List<String> photos, List<RowError> errors) {
    }

    /**
     * @param cells  text of each column, by column code
     * @param family family of the sheet, or empty for a CSV file
     * @param files  lower-case names of the photos sent with the file
     */
    Checked check(Map<String, String> cells, Optional<CategoryFamily> family, Set<String> files) {
        List<RowError> errors = new ArrayList<>();
        ObjectNode body = json.createObjectNode();

        String ref = text(cells, ImportColumns.REF);
        if (ref == null) {
            errors.add(RowError.of(ImportColumns.REF, "ref.required"));
        } else if (ref.length() > REF_MAX) {
            errors.add(RowError.of(ImportColumns.REF, "ref.too-long"));
        }

        Optional<Subcategory> subcategory = subcategory(text(cells, ImportColumns.CATEGORY), family);
        if (subcategory.isEmpty()) {
            errors.add(text(cells, ImportColumns.CATEGORY) == null
                    ? RowError.of(ImportColumns.CATEGORY, "category.required")
                    : new RowError(ImportColumns.CATEGORY, "category.unknown", text(cells, ImportColumns.CATEGORY)));
        } else {
            body.put("categoryCode", subcategory.get().code());
        }
        putText(body, "title", text(cells, ImportColumns.TITLE));
        putText(body, "description", text(cells, ImportColumns.DESCRIPTION));
        price(text(cells, ImportColumns.PRICE), body, errors);
        String negotiable = text(cells, ImportColumns.NEGOTIABLE);
        if (negotiable != null) {
            Boolean value = bool(negotiable);
            if (value == null) {
                errors.add(new RowError(ImportColumns.NEGOTIABLE, "boolean.invalid", negotiable));
            } else {
                body.put("negotiable", value);
            }
        }
        places(cells, body, errors);
        if (subcategory.isPresent()) {
            attributes(cells, subcategory.get(), body, errors);
        }
        List<String> photos = photos(text(cells, ImportColumns.PHOTOS), files, errors);

        if (subcategory.isPresent()) {
            // Only the rules of the form left: lengths, ranges, coherence, required fields
            ImportedListings.Check check = listings.check(body);
            Set<String> columns = new LinkedHashSet<>();
            errors.forEach(error -> columns.add(error.column()));
            for (FieldError error : check.errors()) {
                String column = column(error.field());
                if (columns.add(column)) {
                    errors.add(RowError.of(column, code(error)));
                }
            }
            for (String missing : check.missing()) {
                String column = column(missing);
                if (columns.add(column)) {
                    errors.add(RowError.of(column, column.startsWith(ImportColumns.ATTRIBUTE_PREFIX)
                            ? "attribute.required" : column + ".required"));
                }
            }
        }
        return new Checked(ref, body, photos, List.copyOf(errors));
    }

    private Optional<Subcategory> subcategory(String typed, Optional<CategoryFamily> family) {
        List<CategoryFamily> families = family.map(List::of).orElseGet(referentials::categories);
        List<Subcategory> candidates = families.stream().flatMap(f -> f.subcategories().stream()).toList();
        if (typed == null) {
            // A family with a single subcategory needs no category column
            return candidates.size() == 1 && family.isPresent() ? Optional.of(candidates.get(0)) : Optional.empty();
        }
        String key = Names.key(typed);
        return candidates.stream().filter(s -> key.equals(Names.key(s.code())) || matches(key, s.label())).findFirst();
    }

    private void price(String typed, ObjectNode body, List<RowError> errors) {
        if (typed == null) {
            // No price: on quote, refused by the form where the category does not allow it
            body.put("priceMode", "ON_QUOTE");
            return;
        }
        String compact = typed.replaceAll("[\\s\\u00a0\\u202f]", "").replaceAll("(?i)(dt|tnd|د\\.?ت\\.?)$", "");
        Long value = null;
        if (WHOLE.matcher(compact).matches()) {
            value = Long.parseLong(compact);
        } else {
            Matcher decimal = DECIMAL.matcher(compact);
            if (decimal.matches() && decimal.group(2).chars().allMatch(c -> c == '0')) {
                value = Long.parseLong(decimal.group(1));
            } else if (decimal.matches() || compact.matches("^\\d+[.,]\\d+[.,]\\d+$")) {
                errors.add(new RowError(ImportColumns.PRICE, "price.whole-dinars", typed));
                return;
            }
        }
        if (value == null) {
            errors.add(new RowError(ImportColumns.PRICE, "price.invalid", typed));
            return;
        }
        body.put("priceMode", "FIXED");
        body.put("price", value);
    }

    private void places(Map<String, String> cells, ObjectNode body, List<RowError> errors) {
        String typedGovernorate = text(cells, ImportColumns.GOVERNORATE);
        if (typedGovernorate == null) {
            return;
        }
        String key = Names.key(typedGovernorate);
        Optional<Governorate> governorate = referentials.governorates().stream()
                .filter(g -> key.equals(Names.key(g.code())) || matches(key, g.label())).findFirst();
        if (governorate.isEmpty()) {
            errors.add(new RowError(ImportColumns.GOVERNORATE, "governorate.unknown", typedGovernorate));
            return;
        }
        body.put("governorateCode", governorate.get().code());
        String typedDelegation = text(cells, ImportColumns.DELEGATION);
        if (typedDelegation == null) {
            return;
        }
        String delegationKey = Names.key(typedDelegation);
        Optional<Delegation> delegation = referentials.delegationsOf(governorate.get().code()).stream()
                .filter(d -> delegationKey.equals(Names.key(d.code()))
                        || delegationKey.equals(Names.key(d.code().substring(d.code().indexOf('.') + 1)))
                        || matches(delegationKey, d.label()))
                .findFirst();
        if (delegation.isEmpty()) {
            errors.add(new RowError(ImportColumns.DELEGATION, "delegation.unknown", typedDelegation));
        } else {
            body.put("delegationCode", delegation.get().code());
        }
    }

    private void attributes(Map<String, String> cells, Subcategory subcategory, ObjectNode body,
            List<RowError> errors) {
        ObjectNode attributes = json.createObjectNode();
        for (Attribute attribute : referentials.attributesOf(subcategory.code())) {
            String column = ImportColumns.ATTRIBUTE_PREFIX + attribute.code();
            String typed = text(cells, column);
            if (typed == null) {
                continue;
            }
            switch (attribute.type()) {
                case INTEGER -> {
                    String digits = typed.replaceAll("[\\s\\u00a0\\u202f]", "").replaceAll("[.,]0+$", "");
                    if (digits.matches("^-?\\d{1,10}$")) {
                        attributes.put(attribute.code(), Long.parseLong(digits));
                    } else {
                        errors.add(new RowError(column, "attribute.invalid-number", typed));
                    }
                }
                case BOOLEAN -> {
                    Boolean value = bool(typed);
                    if (value == null) {
                        errors.add(new RowError(column, "boolean.invalid", typed));
                    } else {
                        attributes.put(attribute.code(), value);
                    }
                }
                case ENUM -> {
                    String key = Names.key(typed);
                    Optional<EnumValue> value = attribute.values().stream()
                            .filter(v -> key.equals(Names.key(v.code())) || matches(key, v.label())).findFirst();
                    if (value.isEmpty()) {
                        errors.add(new RowError(column, "attribute.unknown-choice", typed));
                    } else {
                        attributes.put(attribute.code(), value.get().code());
                    }
                }
                case TEXT -> attributes.put(attribute.code(), typed);
            }
        }
        if (!attributes.isEmpty()) {
            body.set("attributes", attributes);
        }
    }

    private List<String> photos(String typed, Set<String> files, List<RowError> errors) {
        if (typed == null) {
            errors.add(RowError.of(ImportColumns.PHOTOS, "photos.required"));
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (String part : typed.split("[;,\\n]")) {
            String name = part.strip();
            if (!name.isEmpty() && !names.contains(name)) {
                names.add(name);
            }
        }
        if (names.isEmpty()) {
            errors.add(RowError.of(ImportColumns.PHOTOS, "photos.required"));
        } else if (names.size() > photoProperties.maxPerListing()) {
            errors.add(new RowError(ImportColumns.PHOTOS, "photos.too-many",
                    String.valueOf(photoProperties.maxPerListing())));
        } else {
            names.stream().filter(name -> !files.contains(name.toLowerCase(java.util.Locale.ROOT))).findFirst()
                    .ifPresent(name -> errors.add(new RowError(ImportColumns.PHOTOS, "photo.not-found", name)));
        }
        return List.copyOf(names);
    }

    /** Column of a member of the body. */
    private static String column(String field) {
        if (field.startsWith("attributes.")) {
            return ImportColumns.ATTRIBUTE_PREFIX + field.substring("attributes.".length());
        }
        return switch (field) {
            case "categoryCode" -> ImportColumns.CATEGORY;
            case "priceMode", "price" -> ImportColumns.PRICE;
            case "governorateCode" -> ImportColumns.GOVERNORATE;
            case "delegationCode" -> ImportColumns.DELEGATION;
            case "photos" -> ImportColumns.PHOTOS;
            default -> field;
        };
    }

    private static String code(FieldError error) {
        // "price-mode.not-allowed": no price for a category sold at a fixed price
        return "price-mode.not-allowed".equals(error.code()) ? "price.required" : error.code();
    }

    private static boolean matches(String key, Labels label) {
        return key.equals(Names.key(label.fr())) || key.equals(Names.key(label.ar()))
                || key.equals(Names.key(label.en()));
    }

    private static Boolean bool(String typed) {
        String key = Names.key(typed);
        if (YES.contains(key)) {
            return true;
        }
        return NO.contains(key) ? false : null;
    }

    private static void putText(ObjectNode body, String member, String value) {
        if (value != null) {
            body.put(member, value);
        }
    }

    private static String text(Map<String, String> cells, String column) {
        String value = cells.get(column);
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Cells of a line by column code, from the recognized headers. */
    static Map<String, String> cells(List<String> line, Map<Integer, Column> headers) {
        Map<String, String> cells = new LinkedHashMap<>();
        headers.forEach((index, column) -> {
            String value = index < line.size() ? line.get(index) : "";
            if (value != null && !value.isBlank()) {
                cells.put(column.code(), value.strip());
            }
        });
        return cells;
    }
}
