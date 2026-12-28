package com.soukly.user.pro;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

interface ProProfileRepository extends JpaRepository<ProProfile, UUID> {

    Optional<ProProfile> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<ProProfile> findByBadgeStatusAndClosedAtIsNullOrderByBadgeRequestedAtAsc(BadgeStatus status, Limit limit);

    List<ProProfile> findByClosedAtIsNullOrderByUpdatedAtDesc(Limit limit);

    List<ProProfile> findByApprovalAndClosedAtIsNullOrderByApprovalRequestedAtAsc(ProfileApproval approval,
            Limit limit);

    List<ProProfile> findByBadgeStatusAndApprovalAndClosedAtIsNullOrderByBadgeRequestedAtAsc(BadgeStatus status,
            ProfileApproval approval, Limit limit);
}
