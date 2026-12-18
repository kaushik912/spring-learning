package com.kaushik.ticketing.auth;

import org.springframework.security.oauth2.jwt.Jwt;

/** The acting user is always the JWT subject. */
public final class CurrentUser {

    private CurrentUser() {}

    public static long id(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
