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

    private User getAuthenticatedUser(UserDetails userDetails) {
        return userService.getUserByEmail(userDetails.getUsername())
                .orElseThrow(() -> new UserNotFoundException("User not found"));
    }

    @PostMapping("/checkout")
    public ResponseEntity<OrderResponse> checkout(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody CreateOrderRequest request) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.createOrder(user, request));
    }

    @PostMapping("/simulate-payment")
    public ResponseEntity<OrderResponse> simulatePayment(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody SimulatePaymentRequest request) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.simulatePayment(user, request));
    }

    @GetMapping("/my-orders")
    public ResponseEntity<List<OrderResponse>> getMyOrders(
            @AuthenticationPrincipal UserDetails userDetails) {
        User user = getAuthenticatedUser(userDetails);
        return ResponseEntity.ok(purchaseService.getUserOrders(user));
    }

    @GetMapping("/my-subscription")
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
