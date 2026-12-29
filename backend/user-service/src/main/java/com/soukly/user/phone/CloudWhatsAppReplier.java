package com.soukly.user.phone;

import java.net.http.HttpClient;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Free-form text reply through the WhatsApp Cloud API ({@code POST /{phone-number-id}/messages}, {@code type: text}).
 * It is only sent right after the member wrote to Soukly, so inside the 24-hour customer service window, where no
 * template is needed.
 */
class CloudWhatsAppReplier implements WhatsAppReplier {

    private static final Logger log = LoggerFactory.getLogger(CloudWhatsAppReplier.class);

    private final OtpProperties.WhatsApp properties;
    private final RestClient client;

    CloudWhatsAppReplier(OtpProperties otp) {
        this.properties = otp.whatsapp();
        HttpClient http = HttpClient.newBuilder().connectTimeout(otp.connectTimeout()).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(otp.readTimeout());
        this.client = RestClient.builder().requestFactory(requests).baseUrl(properties.baseUrl().toString()).build();
    }

    @Override
    public void reply(String phoneE164, String text) {
        Map<String, Object> body = Map.of(
                "messaging_product", "whatsapp",
                "recipient_type", "individual",
                "to", phoneE164.substring(1),
                "type", "text",
                "text", Map.of("preview_url", false, "body", text));
        try {
            client.post()
                    .uri("/{version}/{phoneNumberId}/messages", properties.graphVersion(), properties.phoneNumberId())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.accessToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("WhatsApp reply to {} failed: {}", PhoneMask.mask(phoneE164), e.getClass().getSimpleName());
        }
    }
}
