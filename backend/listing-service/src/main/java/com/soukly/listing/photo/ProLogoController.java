package com.soukly.listing.photo;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** {@code POST /api/listings/pro-logos} (multipart {@code file}): the logo of the pro form (PRO-01). */
@RestController
class ProLogoController {

    private final ProLogoService logos;

    ProLogoController(ProLogoService logos) {
        this.logos = logos;
    }

    @PostMapping(path = "/listings/pro-logos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<ProLogoService.Logo> upload(@AuthenticationPrincipal Jwt jwt, @RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(logos.upload(UUID.fromString(jwt.getSubject()), file));
    }
}
