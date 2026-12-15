package com.internhiring.backend.controller;

import com.internhiring.backend.dto.CreateOrderRequest;
import com.internhiring.backend.dto.OrderResponse;
import com.internhiring.backend.dto.SimulatePaymentRequest;
import com.internhiring.backend.dto.UserSubscriptionResponse;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.UserNotFoundException;
import com.internhiring.backend.service.PurchaseService;
import com.internhiring.backend.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/purchases")
@RequiredArgsConstructor
public class PurchaseController {

    private final PurchaseService purchaseService;
    private final UserService userService;
    private final com.internhiring.backend.service.StripeService stripeService;

    private User getAuthenticatedUser(UserDetails userDetails) {
        return userService.getUserByEmail(userDetails.getUsername())
                .orElseThrow(() -> new UserNotFoundException("User not found"));
    }

    @PostMapping("/checkout")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<OrderResponse> checkout(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody CreateOrderRequest request) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.createOrder(user, request));
    }

    @PostMapping("/simulate-payment")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<OrderResponse> simulatePayment(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody SimulatePaymentRequest request) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.simulatePayment(user, request));
    }

    @GetMapping("/stripe/config")
    public ResponseEntity<java.util.Map<String, String>> getStripeConfig() {
        return ResponseEntity.ok(java.util.Map.of("publishableKey", stripeService.getPublicKey()));
    }

    @PostMapping("/stripe/create-checkout-session")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<com.internhiring.backend.dto.StripeSessionResponse> createStripeCheckoutSession(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody com.internhiring.backend.dto.CreateStripeSessionRequest request) throws com.stripe.exception.StripeException {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(stripeService.createCheckoutSession(user, request));
    }

    @PostMapping("/stripe/verify-session")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<OrderResponse> verifyStripeSession(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody com.internhiring.backend.dto.VerifyStripeSessionRequest request) throws com.stripe.exception.StripeException {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(stripeService.verifySession(user, request.getSessionId()));
    }

    @PostMapping("/stripe/webhook")
    public ResponseEntity<java.util.Map<String, Boolean>> handleStripeWebhook(
            @RequestBody String payload,
            @org.springframework.web.bind.annotation.RequestHeader(value = "Stripe-Signature", required = false) String sigHeader) {
        stripeService.processWebhook(payload, sigHeader);
        return ResponseEntity.ok(java.util.Map.of("received", true));
    }

    @PostMapping("/{orderCode}/cancel")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<OrderResponse> cancelOrder(
            @AuthenticationPrincipal UserDetails userDetails,
            @org.springframework.web.bind.annotation.PathVariable String orderCode) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.cancelOrder(user, orderCode));
    }

    @GetMapping("/my-orders")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<List<OrderResponse>> getMyOrders(
            @AuthenticationPrincipal UserDetails userDetails) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.getUserOrders(user));
    }

    @GetMapping("/my-subscription")
    @PreAuthorize("hasAnyRole('CANDIDATE', 'RECRUITER')")
    public ResponseEntity<UserSubscriptionResponse> getMySubscription(
            @AuthenticationPrincipal UserDetails userDetails) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.getCurrentSubscription(user));
    }

    @GetMapping("/admin/all-orders")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<OrderResponse>> getAllOrders() {
        return ResponseEntity.ok(purchaseService.getAllOrders());
    }
}
