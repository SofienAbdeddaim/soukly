package com.soukly.listing.imports;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.soukly.listing.seller.SellerPros;

/**
 * Lets an import request ({@code POST /listings/imports}) be read only when the caller is a pro (403
 * {@code not-a-pro}) with no other import being sent or checked ({@code import.in-progress}), and while fewer than
 * {@code imports.max-uploads} import requests are being read on the service ({@code import.busy}). Refusals answer
 * before the body is read, through the usual error handling.
 */
class ImportUploadGuard extends OncePerRequestFilter {

    private final SellerPros pros;
    private final ImportRepository repository;
    private final HandlerExceptionResolver exceptionResolver;
    private final Semaphore uploads;
    private final Set<UUID> uploading = ConcurrentHashMap.newKeySet();

    ImportUploadGuard(SellerPros pros, ImportRepository repository, int maxUploads,
            HandlerExceptionResolver exceptionResolver) {
        this.pros = pros;
        this.repository = repository;
        this.exceptionResolver = exceptionResolver;
        this.uploads = new Semaphore(Math.max(1, maxUploads));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            // Refused by the security rules already; nothing to read for anyone else
            chain.doFilter(request, response);
            return;
        }
        UUID owner = UUID.fromString(jwt.getSubject());
        if (!pros.isPro(owner)) {
            refuse(request, response, new NotAProException());
            return;
        }
        if (!uploading.add(owner)) {
            refuse(request, response, new ImportRefusedException("import.in-progress"));
            return;
        }
        try {
            if (repository.processing(owner)) {
                refuse(request, response, new ImportRefusedException("import.in-progress"));
                return;
            }
            if (!uploads.tryAcquire()) {
                refuse(request, response, new ImportRefusedException("import.busy"));
                return;
            }
            try {
                chain.doFilter(request, response);
            } finally {
                uploads.release();
            }
        } finally {
            uploading.remove(owner);
        }
    }

    private void refuse(HttpServletRequest request, HttpServletResponse response, RuntimeException refusal)
            throws ServletException {
        // The body is left unread: the connection is closed after the answer rather than drained
        response.setHeader("Connection", "close");
        if (exceptionResolver.resolveException(request, response, null, refusal) == null) {
            throw new ServletException(refusal);
        }
    }
}
