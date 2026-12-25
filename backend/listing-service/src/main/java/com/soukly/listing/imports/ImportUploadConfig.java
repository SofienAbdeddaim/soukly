package com.soukly.listing.imports;

import jakarta.servlet.MultipartConfigElement;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.util.unit.DataSize;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.soukly.listing.seller.SellerPros;

/**
 * The large uploads of the bulk import (PRO-02) without raising the limits of the rest of the service.
 *
 * <p>The size of a multipart request is a setting of the servlet that reads it. {@code POST /listings/imports}
 * therefore gets a dispatcher servlet of its own, mapped to that exact path and sharing the application context (same
 * controllers, same error handling), with {@code imports.max-upload-size} as its limit; every other path keeps
 * {@code spring.servlet.multipart.*} (a few megabytes). The request is read before any controller runs, so
 * {@link ImportUploadGuard} first checks that the caller is a pro with no other import going, after the security
 * filters and before a byte of the body is written to disk.
 */
@Configuration(proxyBeanMethods = false)
class ImportUploadConfig {

    static final String PATH = "/listings/imports";

    @Bean
    ServletRegistrationBean<DispatcherServlet> importUploadServlet(WebApplicationContext context,
            ImportProperties properties) {
        ServletRegistrationBean<DispatcherServlet> registration = new ServletRegistrationBean<>(
                new DispatcherServlet(context), PATH);
        registration.setName("importUploadServlet");
        registration.setLoadOnStartup(1);
        long max = properties.maxUploadSize().toBytes();
        registration.setMultipartConfig(
                new MultipartConfigElement("", max, max, (int) DataSize.ofMegabytes(1).toBytes()));
        return registration;
    }

    /** After the security filters (which run at {@code -100}), so the caller is known. */
    @Bean
    FilterRegistrationBean<ImportUploadGuard> importUploadGuard(SellerPros pros, ImportRepository repository,
            ImportProperties properties,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        FilterRegistrationBean<ImportUploadGuard> registration = new FilterRegistrationBean<>(
                new ImportUploadGuard(pros, repository, properties.maxUploads(), exceptionResolver));
        registration.addUrlPatterns(PATH);
        registration.setOrder(Ordered.LOWEST_PRECEDENCE);
        return registration;
    }
}
