package com.soukly.gateway.security;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import com.soukly.common.web.SouklyHeaders;
import com.soukly.gateway.config.GatewayProperties;

/**
 * CORS for the front end in local development and for the mobile app ({@code https://localhost},
 * {@code capacitor://localhost}), which calls the API from another origin in every environment. On the web site
 * the front end and the API share the same origin behind the reverse proxy, so CORS is not used there. Every request
 * header the front end sends must be listed here, or the app's requests fail while the web site works.
 */
@Configuration(proxyBeanMethods = false)
class CorsConfig {

    @Bean
    CorsConfigurationSource corsConfigurationSource(GatewayProperties properties) {
        List<String> origins = properties.cors().allowedOrigins();
        if (origins == null || origins.isEmpty() || origins.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalStateException(
                    "CORS_ALLOWED_ORIGINS must list exact origins: credentials are allowed, so '*' is forbidden");
        }
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowCredentials(true);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        // If-Match: optimistic locking of listing updates (the publish form's autosave).
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE,
                HttpHeaders.ACCEPT_LANGUAGE, HttpHeaders.IF_MATCH, SouklyHeaders.REQUEST_ID, SouklyHeaders.CLIENT,
                SouklyHeaders.VISITOR_ID));
        // Retry-After: read by the front end on 429 answers to show the wait.
        cors.setExposedHeaders(List.of(SouklyHeaders.REQUEST_ID, HttpHeaders.RETRY_AFTER));
        cors.setMaxAge(properties.cors().maxAge());

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }
}
