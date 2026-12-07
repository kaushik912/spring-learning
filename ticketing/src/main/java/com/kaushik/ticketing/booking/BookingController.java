package com.kaushik.ticketing.booking;

import com.kaushik.ticketing.auth.CurrentUser;
import com.kaushik.ticketing.common.RateLimiter;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
public class BookingController {

    /** userId is ignored when a JWT is present; only used unauthenticated (benchmark profile). */
    public record BookingRequest(@NotNull Long seatId, Long userId) {}

    public record BookingDto(Long id, Long seatId, Long userId, BookingStatus status, Instant expiresAt) {}

    private final BookingService service;
    private final RateLimiter rateLimiter;

    /** {@code strategy} is honoured only under the {@code benchmark} profile. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingDto reserve(@Valid @RequestBody BookingRequest request,
                              @RequestParam(required = false) StrategyType strategy,
                              @AuthenticationPrincipal Jwt jwt) {
        long userId = CurrentUser.resolve(jwt, request.userId());
        rateLimiter.checkHold(userId);
        var b = service.reserve(request.seatId(), userId, strategy);
        return new BookingDto(b.getId(), b.getSeatId(), b.getUserId(), b.getStatus(), b.getExpiresAt());
    }
}
