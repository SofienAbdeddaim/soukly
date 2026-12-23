package com.soukly.messaging.directory;

import java.net.URI;
import java.net.http.HttpClient;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.soukly.messaging.MessagingProperties;

/** REST clients of the internal endpoints of the other services, with the shared token and short timeouts. */
final class InternalClients {

    static final String TOKEN_HEADER = "X-Internal-Token";

    private InternalClients() {
    }

    static RestClient of(URI baseUrl, MessagingProperties properties) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(properties.readTimeout());
        String token = properties.internalApiToken() == null ? "" : properties.internalApiToken();
        return RestClient.builder()
                .requestFactory(requests)
                .baseUrl(baseUrl.toString())
                .defaultHeader(TOKEN_HEADER, token)
                .build();
    }
}
