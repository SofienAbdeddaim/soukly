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
 * Limits the anonymous visit pings of the owner dashboard ({@code POST /api/traffic/pings}) per client IP, so that one
 * client cannot inflate the visitor counts with random visitor ids. Runs after {@code RequestIdFilter}, before
 * security.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 13)
class TrafficRateLimitFilter extends RateLimitFilter {

    TrafficRateLimitFilter(GatewayProperties properties, ProblemResponseWriter problems) {
        super(ServerWebExchangeMatchers.pathMatchers(HttpMethod.POST, "/api/traffic/pings"),
                properties.rateLimit().trafficPerMinute(), new ClientIpResolver(properties.trustedProxies()),
                problems, "Too many visit pings. Please try again later.");
    }

    @Override
    String key(ServerWebExchange exchange, String clientIp) {
        return clientIp;
    }
}
