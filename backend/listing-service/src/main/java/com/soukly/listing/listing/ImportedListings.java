package com.soukly.listing.listing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.listing.referential.ReferentialService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the bulk import of PRO-02 needs from the listings: the checks of the publish form (ANN-01, ANN-04) on a row
 * before anything is created, the drafts it creates with the pro's own reference, the update of a listing imported
 * again, and the publication of the batch with one share choice (SOC-03).
 */
@Service
public class ImportedListings {

    private final ListingService listings;
    private final DraftEditor editor;
    private final ReferentialService referentials;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    ImportedListings(ListingService listings, DraftEditor editor, ReferentialService referentials, JdbcClient jdbc,
            JsonMapper json) {
        this.listings = listings;
        this.editor = editor;
        this.referentials = referentials;
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * The result of the checks of a row.
     *
     * @param errors  invalid values, by member of the body ({@code price}, {@code attributes.year}...)
     * @param missing required members still empty, photos left aside
     */
    public record Check(List<FieldError> errors, List<String> missing) {

        public boolean valid() {
            return errors.isEmpty() && missing.isEmpty();
        }
    }

    /** A listing of the pro with this reference. */
    public record Match(UUID id, ListingStatus status) {
    }

    /** Checks a creation body as the publish form would, without saving anything. */
    public Check check(JsonNode body) {
        DraftEditor.Edit edit;
        try {
            edit = editor.create(body);
        } catch (InvalidListingException e) {
            return new Check(e.errors(), List.of());
        }
        ListingContent content = edit.content();
        var definitions = referentials.findSubcategory(content.categoryCode()).isPresent()
                ? referentials.attributesOf(content.categoryCode())
                : null;
        List<String> missing = ListingViews.missingFields(content, definitions, false);
        return new Check(List.of(), missing);
    }

    /** The listing of {@code ownerId} with this reference, deleted ones left out. */
    @Transactional(readOnly = true)
    public Optional<Match> byRef(UUID ownerId, String ref) {
        return jdbc.sql("""
                SELECT id, status FROM listings
                WHERE owner_id = :owner AND external_ref = :ref AND status <> 'DELETED'""")
                .param("owner", ownerId).param("ref", ref)
                .query((rs, n) -> new Match(rs.getObject("id", UUID.class), ListingStatus.valueOf(rs.getString("status"))))
                .optional();
    }

    /** Another listing of {@code ownerId} (not deleted) has the same title, price and category. */
    @Transactional(readOnly = true)
    public boolean looksLikeDuplicate(UUID ownerId, String title, Long price, String categoryCode, UUID except) {
        if (title == null || categoryCode == null) {
            return false;
        }
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM listings
                    WHERE owner_id = :owner AND status <> 'DELETED' AND category_code = :category
                    AND lower(title) = lower(:title) AND price_tnd IS NOT DISTINCT FROM :price
                    AND (CAST(:except AS uuid) IS NULL OR id <> CAST(:except AS uuid)))""")
                .param("owner", ownerId).param("category", categoryCode).param("title", title)
                .param("price", price).param("except", except)
                .query(Boolean.class).single();
    }

    /**
     * Creates a draft of {@code ownerId} with the pro's reference.
     *
     * @throws DraftLimitReachedException the account has the maximum number of drafts
     * @throws InvalidListingException    an invalid value
     */
    @Transactional
    public UUID create(UUID ownerId, JsonNode body, String ref) {
        UUID id = listings.create(ownerId, body).listing().id();
        setRef(id, ref);
        return id;
    }

    /**
     * Applies the row to a listing imported before: a draft, or a published, expired or deactivated listing changed
     * like an edit of ANN-05 ({@code listing.updated}, never posted again). The category of a listing that was
     * published stays.
     */
    @Transactional
    public void update(UUID ownerId, UUID id, ObjectNode body, boolean wasPublished) {
        if (wasPublished) {
            body.remove(DraftEditor.CATEGORY_CODE);
        }
        listings.update(ownerId, id, "*", body);
    }

    /**
     * Publishes a draft of the import with the share choice of the batch (SOC-03).
     *
     * @param shareTo networks of the seller to post on, empty for none
     */
    @Transactional
    public void publish(UUID ownerId, UUID id, List<String> shareTo, Boolean houseShare) {
        ObjectNode share = json.createObjectNode();
        shareTo.forEach(share.putArray(DraftEditor.SHARE_TO)::add);
        if (houseShare != null) {
            share.put(DraftEditor.HOUSE_SHARE, houseShare);
        }
        listings.update(ownerId, id, "*", share);
        listings.publish(ownerId, id);
    }

    private void setRef(UUID id, String ref) {
        jdbc.sql("UPDATE listings SET external_ref = :ref WHERE id = :id").param("ref", ref).param("id", id).update();
    }
}
