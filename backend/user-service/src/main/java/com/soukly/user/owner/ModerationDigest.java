package com.soukly.user.owner;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.OptionalLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.internal.InternalApiProperties;
import com.soukly.user.mail.ListingReminderMailer;

/**
 * Once a day at 9:00 in Tunisia (ADM-01), the owners of Soukly ({@code OWNER_EMAILS}) get the number of reported
 * listings waiting for a decision, read from listing-service ({@code GET /internal/moderation/open-count}); nothing
 * when the queue is empty. The count only: no listing, no member. One instance per environment runs the job.
 */
@Component
class ModerationDigest {

    private static final Logger log = LoggerFactory.getLogger(ModerationDigest.class);

    private final RestClient client;
    private final OwnerProperties owners;
    private final UserAccountRepository accounts;
    private final ListingReminderMailer mailer;

    ModerationDigest(@Value("${soukly.user.listing-service.base-url:http://localhost:8082}") String baseUrl,
            InternalApiProperties internalApi, OwnerProperties owners, UserAccountRepository accounts,
            ListingReminderMailer mailer) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder()
                .requestFactory(requests)
                .baseUrl(baseUrl)
                .defaultHeader("X-Internal-Token", internalApi.token() == null ? "" : internalApi.token())
                .build();
        this.owners = owners;
        this.accounts = accounts;
        this.mailer = mailer;
    }

    @Scheduled(cron = "${soukly.user.owner.moderation-digest-cron:0 0 9 * * *}", zone = "Africa/Tunis")
    void sendDaily() {
        if (owners.emails().isEmpty()) {
            return;
        }
        openCount().ifPresent(this::send);
    }

    /** Sends {@code count} to every active owner account; nothing when it is 0. */
    void send(long count) {
        if (count == 0) {
            return;
        }
        int sent = 0;
        for (String email : owners.emails()) {
            UserAccount owner = accounts.findByEmail(email).orElse(null);
            if (owner == null || owner.status() != AccountStatus.ACTIVE) {
                continue;
            }
            try {
                mailer.sendModerationDigest(owner, count);
                sent++;
            } catch (ListingReminderMailer.ReminderNotSentException e) {
                // Tomorrow's email carries the count again
                log.warn("Moderation digest not sent: {}", e.getMessage());
            }
        }
        log.info("Moderation digest: {} open report(s), sent to {} owner(s)", count, sent);
    }

    /** Empty when listing-service did not answer. */
    OptionalLong openCount() {
        try {
            Count count = client.get().uri("/internal/moderation/open-count")
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(Count.class);
            return count == null ? OptionalLong.empty() : OptionalLong.of(count.count());
        } catch (RestClientException e) {
            log.warn("listing-service did not answer the open reports count: {}", e.getClass().getSimpleName());
            return OptionalLong.empty();
        }
    }

    record Count(long count) {
    }
}
