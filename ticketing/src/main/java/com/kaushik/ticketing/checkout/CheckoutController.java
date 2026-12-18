package com.kaushik.ticketing.checkout;

import com.kaushik.ticketing.checkout.CheckoutService.CheckoutRequest;
import com.kaushik.ticketing.checkout.CheckoutService.CheckoutResponse;
import com.kaushik.ticketing.auth.CurrentUser;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService service;

    @PostMapping("/checkout")
    public CheckoutResponse checkout(@RequestHeader("Idempotency-Key") @NotBlank String key,
                                     @RequestBody CheckoutRequest request,
                                     @AuthenticationPrincipal Jwt jwt) {
        // any userId in the body is ignored: the JWT decides who is paying
        return service.checkout(key, new CheckoutRequest(request.bookingId(), CurrentUser.id(jwt)));
    }
}
