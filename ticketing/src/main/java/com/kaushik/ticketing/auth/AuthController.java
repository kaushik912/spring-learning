package com.kaushik.ticketing.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;

/** Self-registration always yields role USER; ADMINs are seeded/promoted in the DB. */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    public record Credentials(@NotBlank @Email String email, @NotBlank @Size(min = 8, max = 72) String password) {}

    public record TokenResponse(String token, Long userId, String role, Instant expiresAt) {}

    private static final Duration TOKEN_TTL = Duration.ofHours(8);

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwtEncoder;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse register(@Valid @RequestBody Credentials c) {
        try {
            long id = jdbc.sql("INSERT INTO users (email, password_hash) VALUES (:e, :p) RETURNING id")
                    .param("e", c.email().toLowerCase()).param("p", encoder.encode(c.password()))
                    .query(Long.class).single();
            return token(id, "USER");
        } catch (DuplicateKeyException e) {
            if (e.getMessage() != null && e.getMessage().contains("users_email_key")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
            }
            throw e;
        }
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody Credentials c) {
        var row = jdbc.sql("SELECT id, password_hash, role FROM users WHERE email = :e")
                .param("e", c.email().toLowerCase())
                .query((rs, n) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getString(3)})
                .optional();
        if (row.isEmpty() || !encoder.matches(c.password(), (String) row.get()[1])) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bad credentials");
        }
        return token((Long) row.get()[0], (String) row.get()[2]);
    }

    private TokenResponse token(long userId, String role) {
        var now = Instant.now();
        var exp = now.plus(TOKEN_TTL);
        var claims = JwtClaimsSet.builder().subject(String.valueOf(userId)).claim("role", role)
                .issuedAt(now).expiresAt(exp).build();
        var jwt = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
        return new TokenResponse(jwt.getTokenValue(), userId, role, exp);
    }
}
