package com.soukly.messaging.directory;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.soukly.messaging.MessagingProperties;

/**
 * Display names and photos of the members, from the public profile of user-service, kept in memory for
 * {@link MessagingProperties.UserService#profileCacheTtl()} including the answer "no active account". A conversation
 * never fails because user-service is down: the name is then unknown for this answer only. Names are never logged.
 */
@Component
public class MemberDirectory {

    private static final Logger log = LoggerFactory.getLogger(MemberDirectory.class);

    private final RestClient client;
    private final Cache<UUID, Optional<Member>> members;

    MemberDirectory(MessagingProperties properties) {
        this.client = InternalClients.of(properties.userService().baseUrl(), properties);
        this.members = Caffeine.newBuilder()
                .expireAfterWrite(properties.userService().profileCacheTtl())
                .maximumSize(properties.userService().profileCacheSize())
                .build();
    }

    /** @return empty for an account that is not active (closed, deleted) or when user-service did not answer */
    public Optional<Member> member(UUID userId) {
        Optional<Member> cached = members.getIfPresent(userId);
        if (cached != null) {
            return cached;
        }
        try {
            PublicProfile profile = client.get().uri("/internal/users/{id}/public-profile", userId)
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(PublicProfile.class);
            Optional<Member> member = Optional.ofNullable(profile).filter(p -> p.displayName() != null)
                    .map(p -> new Member(p.displayName(), p.photoUrl()));
            members.put(userId, member);
            return member;
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                members.put(userId, Optional.empty());
            } else {
                log.error("user-service refused an internal call with {}", e.getStatusCode().value());
            }
            return Optional.empty();
        } catch (RestClientException e) {
            log.warn("user-service is unavailable: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * What the other side of a conversation sees of a member.
     *
     * @param photoUrl logo of the open shop of a pro, null for a private account
     */
    public record Member(String displayName, String photoUrl) {
    }

    /** Body of {@code GET /internal/users/{id}/public-profile}. */
    record PublicProfile(String displayName, String memberSince, String photoUrl) {
    }
}
