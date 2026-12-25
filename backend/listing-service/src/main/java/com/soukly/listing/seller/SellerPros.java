package com.soukly.listing.seller;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The open shops of the pro sellers (table {@code seller_pros}, PRO-01). A closed shop is kept with
 * {@code active = false} and never returned: its listings show the display name of the seller again.
 */
@Repository
public class SellerPros {

    private static final RowMapper<SellerPro> ROW = (rs, row) -> new SellerPro(rs.getObject("seller_id", UUID.class),
            rs.getString("slug"), rs.getString("business_name"), rs.getString("business_type"),
            rs.getBoolean("verified"), rs.getString("logo_key"));

    private final NamedParameterJdbcTemplate jdbc;
    private final String photoBase;

    SellerPros(NamedParameterJdbcTemplate jdbc, @Value("${soukly.listing.photos.public-base-url}") String photoBase) {
        this.jdbc = jdbc;
        this.photoBase = photoBase.replaceAll("/+$", "");
    }

    /** The badge of an open shop. */
    public Optional<ProBadge> badge(UUID sellerId) {
        return of(sellerId).map(this::badge);
    }

    public ProBadge badge(SellerPro pro) {
        return new ProBadge(pro.slug(), pro.businessName(), pro.businessType(), pro.verified(),
                pro.logoKey() == null ? null : URI.create(photoBase + "/" + pro.logoKey()));
    }

    public Optional<SellerPro> of(UUID sellerId) {
        return jdbc.query("SELECT * FROM seller_pros WHERE seller_id = :id AND active",
                Map.of("id", sellerId), ROW).stream().findFirst();
    }

    /** The open shops among {@code sellerIds}, by seller. */
    public Map<UUID, SellerPro> of(Collection<UUID> sellerIds) {
        if (sellerIds.isEmpty()) {
            return Map.of();
        }
        List<SellerPro> pros = jdbc.query("SELECT * FROM seller_pros WHERE seller_id IN (:ids) AND active",
                Map.of("ids", sellerIds), ROW);
        return pros.stream().collect(Collectors.toMap(SellerPro::sellerId, Function.identity()));
    }

    /** The seller of an open shop. */
    public Optional<UUID> sellerOf(String slug) {
        return jdbc.queryForList("SELECT seller_id FROM seller_pros WHERE slug = :slug AND active",
                Map.of("slug", slug), UUID.class).stream().findFirst();
    }

    public boolean isPro(UUID sellerId) {
        return of(sellerId).isPresent();
    }

    /** Applies an event, unless a newer one was applied already. */
    public void apply(UUID sellerId, String slug, String businessName, String businessType, boolean verified,
            boolean active, String logoKey, Instant occurredAt) {
        jdbc.update("""
                INSERT INTO seller_pros (seller_id, slug, business_name, business_type, verified, active, logo_key,
                    updated_at)
                VALUES (:id, :slug, :name, :type, :verified, :active, :logo, :at)
                ON CONFLICT (seller_id) DO UPDATE SET slug = EXCLUDED.slug, business_name = EXCLUDED.business_name,
                    business_type = EXCLUDED.business_type, verified = EXCLUDED.verified, active = EXCLUDED.active,
                    logo_key = EXCLUDED.logo_key, updated_at = EXCLUDED.updated_at
                WHERE seller_pros.updated_at <= EXCLUDED.updated_at
                """, new MapSqlParameterSource().addValue("id", sellerId).addValue("slug", slug)
                .addValue("name", businessName).addValue("type", businessType).addValue("verified", verified)
                .addValue("active", active).addValue("logo", logoKey).addValue("at", Timestamp.from(occurredAt)));
    }

    public void delete(UUID sellerId) {
        jdbc.update("DELETE FROM seller_pros WHERE seller_id = :id", Map.of("id", sellerId));
    }
}
