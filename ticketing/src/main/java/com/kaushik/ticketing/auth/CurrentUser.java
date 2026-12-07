package com.kaushik.ticketing.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

/** Resolves the acting user: JWT subject when authenticated, else the body value (benchmark profile only). */
public final class CurrentUser {

    private CurrentUser() {}

    public static long resolve(Jwt jwt, Long bodyUserId) {
        if (jwt != null) {
            return Long.parseLong(jwt.getSubject());
        }
        if (bodyUserId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "userId required when unauthenticated");
        }
        return bodyUserId;
    }
}
