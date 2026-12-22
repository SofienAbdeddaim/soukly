package com.soukly.gateway.ratelimit;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import com.soukly.gateway.config.GatewayProperties;
import com.soukly.gateway.error.ProblemResponseWriter;

/**
 * Limits the views of listing pages ({@code POST /api/listings/{id}/views}) per client IP, so that one client cannot
 * inflate the view counts with random visitor ids. Runs after {@code RequestIdFilter}, before security.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 12)
class ViewRateLimitFilter extends RateLimitFilter {

    ViewRateLimitFilter(GatewayProperties properties, ProblemResponseWriter problems) {
        super(ServerWebExchangeMatchers.pathMatchers(HttpMethod.POST, "/api/listings/*/views"),
                properties.rateLimit().viewsPerMinute(), new ClientIpResolver(properties.trustedProxies()),
                problems, "Too many views. Please try again later.");
    }

    @Override
    String key(ServerWebExchange exchange, String clientIp) {
        return clientIp;
    }
}
