package com.soukly.user.pro;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Persistable;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * Pro seller profile of an account (PRO-01): the business behind the shop page {@code /{lang}/pro/{slug}} and the
 * state of its "Verified pro" badge. One per account; a pro who goes back to a private account keeps the row, closed,
 * so that its address is never given to another business.
 */
@Entity
@Table(name = "pro_profiles")
public class ProProfile implements Persistable<UUID> {

    @Id
    private UUID userId;

    private String slug;

    private Instant slugChangedAt;

    private String businessName;

    @Enumerated(EnumType.STRING)
    private BusinessType businessType;

    private String governorateCode;

    private String delegationCode;

    private String logoKey;

    private String description;

    private String openingHours;

    private String websiteUrl;

    private String facebookUrl;

    /** RNE number or tax id: the pro and the owners only. */
    private String registrationNumber;

    @Enumerated(EnumType.STRING)
    private BadgeStatus badgeStatus;

    private Instant badgeRequestedAt;

    private Instant decidedAt;

    private UUID decidedBy;

    private String refuseReason;

    private Instant closedAt;

    @Enumerated(EnumType.STRING)
    private ProfileApproval approval;

    private Instant approvalRequestedAt;

    private Instant approvalDecidedAt;

    private UUID approvalDecidedBy;

    private String declineReason;

    private Instant createdAt;

    private Instant updatedAt;

    @Transient
    private boolean isNew = true;

    protected ProProfile() {
    }

    /** @param approved made through an invite link of an owner: no review */
    static ProProfile create(UUID userId, String slug, ProDetails details, boolean approved, Instant now) {
        ProProfile profile = new ProProfile();
        profile.userId = userId;
        profile.slug = slug;
        profile.badgeStatus = BadgeStatus.NONE;
        profile.approval = approved ? ProfileApproval.APPROVED : ProfileApproval.PENDING;
        profile.approvalRequestedAt = now;
        profile.approvalDecidedAt = approved ? now : null;
        profile.createdAt = now;
        profile.apply(details, now);
        return profile;
    }

    /**
     * Replaces the details. A verified badge is reset when the business name or the registration number changes:
     * the owners checked those two.
     *
     * @return whether a verified badge was reset
     */
    boolean update(ProDetails details, Instant now) {
        boolean reset = badgeStatus == BadgeStatus.VERIFIED
                && (!details.businessName().equals(businessName)
                        || !Objects.equals(details.registrationNumber(), registrationNumber));
        apply(details, now);
        if (reset) {
            badgeStatus = BadgeStatus.NONE;
            decidedAt = null;
            decidedBy = null;
        }
        return reset;
    }

    /** Opens again the shop of a pro who had gone back to a private account; the badge has to be asked again. */
    void reopen(Instant now) {
        closedAt = null;
        badgeStatus = BadgeStatus.NONE;
        decidedAt = null;
        decidedBy = null;
        refuseReason = null;
        updatedAt = now;
    }

    /** A declined profile, saved again: back to the owners. */
    void resubmit(Instant now) {
        approval = ProfileApproval.PENDING;
        approvalRequestedAt = now;
        approvalDecidedAt = null;
        approvalDecidedBy = null;
        declineReason = null;
        updatedAt = now;
    }

    /** An owner accepted the profile, or an invite link made it: the shop opens. */
    void approveProfile(UUID ownerId, Instant now) {
        approval = ProfileApproval.APPROVED;
        approvalDecidedAt = now;
        approvalDecidedBy = ownerId;
        declineReason = null;
        updatedAt = now;
    }

    void declineProfile(UUID ownerId, String reason, Instant now) {
        approval = ProfileApproval.DECLINED;
        approvalDecidedAt = now;
        approvalDecidedBy = ownerId;
        declineReason = reason;
        updatedAt = now;
    }

    void changeSlug(String newSlug, Instant now) {
        slug = newSlug;
        slugChangedAt = now;
        updatedAt = now;
    }

    void requestBadge(Instant now) {
        badgeStatus = BadgeStatus.REQUESTED;
        badgeRequestedAt = now;
        refuseReason = null;
        updatedAt = now;
    }

    void approve(UUID ownerId, Instant now) {
        badgeStatus = BadgeStatus.VERIFIED;
        decidedAt = now;
        decidedBy = ownerId;
        refuseReason = null;
        updatedAt = now;
    }

    void refuse(UUID ownerId, String reason, Instant now) {
        badgeStatus = BadgeStatus.REFUSED;
        decidedAt = now;
        decidedBy = ownerId;
        refuseReason = reason;
        updatedAt = now;
    }

    void withdraw(UUID ownerId, Instant now) {
        badgeStatus = BadgeStatus.NONE;
        decidedAt = now;
        decidedBy = ownerId;
        updatedAt = now;
    }

    /** Back to a private account: the shop page answers 410, the listings stay under the display name. */
    void close(Instant now) {
        closedAt = now;
        badgeStatus = BadgeStatus.NONE;
        updatedAt = now;
    }

    private void apply(ProDetails details, Instant now) {
        businessName = details.businessName();
        businessType = details.businessType();
        governorateCode = details.governorateCode();
        delegationCode = details.delegationCode();
        logoKey = details.logoKey();
        description = details.description();
        openingHours = details.openingHours();
        websiteUrl = details.websiteUrl();
        facebookUrl = details.facebookUrl();
        registrationNumber = details.registrationNumber();
        updatedAt = now;
    }

    public boolean active() {
        return closedAt == null;
    }

    /** Not closed and approved by the owners: the shop page, the name and the badge are public. */
    public boolean open() {
        return active() && approval == ProfileApproval.APPROVED;
    }

    public boolean verified() {
        return open() && badgeStatus == BadgeStatus.VERIFIED;
    }

    public ProfileApproval approval() {
        return approval;
    }

    public Instant approvalRequestedAt() {
        return approvalRequestedAt;
    }

    public Instant approvalDecidedAt() {
        return approvalDecidedAt;
    }

    public String declineReason() {
        return declineReason;
    }

    public UUID userId() {
        return userId;
    }

    public String slug() {
        return slug;
    }

    public Instant slugChangedAt() {
        return slugChangedAt;
    }

    public String businessName() {
        return businessName;
    }

    public BusinessType businessType() {
        return businessType;
    }

    public String governorateCode() {
        return governorateCode;
    }

    public String delegationCode() {
        return delegationCode;
    }

    public String logoKey() {
        return logoKey;
    }

    public String description() {
        return description;
    }

    public String openingHours() {
        return openingHours;
    }

    public String websiteUrl() {
        return websiteUrl;
    }

    public String facebookUrl() {
        return facebookUrl;
    }

    public String registrationNumber() {
        return registrationNumber;
    }

    public BadgeStatus badgeStatus() {
        return badgeStatus;
    }

    public Instant badgeRequestedAt() {
        return badgeRequestedAt;
    }

    public Instant decidedAt() {
        return decidedAt;
    }

    public String refuseReason() {
        return refuseReason;
    }

    public Instant closedAt() {
        return closedAt;
    }

    public Instant createdAt() {
        return createdAt;
    }

    @Override
    public UUID getId() {
        return userId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }
}
