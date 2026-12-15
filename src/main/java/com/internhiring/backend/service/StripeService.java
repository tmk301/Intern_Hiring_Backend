package com.internhiring.backend.service;

import com.internhiring.backend.config.StripeConfig;
import com.internhiring.backend.dto.CreateStripeSessionRequest;
import com.internhiring.backend.dto.OrderResponse;
import com.internhiring.backend.dto.StripeSessionResponse;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.entity.ProcessedWebhookEvent;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.ProcessedWebhookEventRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
@Slf4j
public class StripeService {

    private static final String FALLBACK_RETURN_URL = "http://localhost:5173/purchase";

    private final StripeConfig stripeConfig;
    private final SubscriptionPlanService subscriptionPlanService;
    private final OrderRepository orderRepository;
    private final ProcessedWebhookEventRepository processedWebhookEventRepository;
    private final PurchaseService purchaseService;
    private final TransactionTemplate transactionTemplate;

    public StripeSessionResponse createCheckoutSession(User user, CreateStripeSessionRequest request) throws StripeException {
        // Validate client-supplied redirect URLs before touching DB or calling Stripe.
        String baseSuccessUrl = validateReturnUrl(request.getSuccessUrl());
        String baseCancelUrl = validateReturnUrl(request.getCancelUrl());

        Order savedOrder = executeInTransaction(() -> preparePendingOrder(user, request.getPlanId()));
        SubscriptionPlan plan = savedOrder.getPlan();
        String orderCode = savedOrder.getOrderCode();

        String successUrl = appendQuery(baseSuccessUrl, "session_id={CHECKOUT_SESSION_ID}&order_code=" + orderCode);
        String cancelUrl = appendQuery(baseCancelUrl, "status=cancelled&order_code=" + orderCode);

        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setCustomerEmail(user.getEmail())
                .setClientReferenceId(orderCode)
                .putMetadata("orderCode", orderCode)
                .putMetadata("userId", user.getId().toString())
                .putMetadata("planId", plan.getId().toString())
                .setPaymentIntentData(
                        SessionCreateParams.PaymentIntentData.builder()
                                .putMetadata("orderCode", orderCode)
                                .putMetadata("userId", user.getId().toString())
                                .putMetadata("planId", plan.getId().toString())
                                .build()
                )
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl)
                .addLineItem(
                        SessionCreateParams.LineItem.builder()
                                .setQuantity(1L)
                                .setPriceData(
                                        SessionCreateParams.LineItem.PriceData.builder()
                                                .setCurrency("vnd")
                                                .setUnitAmount(plan.getPrice())
                                                .setProductData(
                                                        SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                                                .setName((plan.getTargetRole() == com.internhiring.backend.entity.Role.RECRUITER
                                                                        ? "InternHiring Đối tác - "
                                                                        : "InternHiring Hội viên - ") + plan.getName())
                                                                .setDescription(plan.getDescription() != null && !plan.getDescription().isBlank()
                                                                        ? plan.getDescription()
                                                                        : "Gói đăng ký " + plan.getDurationDays() + " ngày trên InternHiring")
                                                                .build()
                                                )
                                                .build()
                                )
                                .build()
                )
                // Stripe's minimum lifetime; bounds how long after the order hold a payment can still land.
                .setExpiresAt(Instant.now().plus(Duration.ofMinutes(30)).getEpochSecond())
                .build();

        // Call Stripe outside any DB transaction so network latency never holds DB connections.
        Session session = Session.create(params);

        runInTransaction(() -> attachSessionId(savedOrder.getId(), session.getId()));

        log.info("Created Stripe Checkout Session {} for order {}", session.getId(), orderCode);

        return StripeSessionResponse.builder()
                .sessionId(session.getId())
                .checkoutUrl(session.getUrl())
                .orderCode(orderCode)
                .amount(plan.getPrice())
                .currency("VND")
                .publishableKey(stripeConfig.getPublicKey())
                .build();
    }

    public OrderResponse verifySession(User user, String sessionId) throws StripeException {
        // Call Stripe outside any DB transaction.
        Session session = Session.retrieve(sessionId);

        return executeInTransaction(() -> {
            Order order = findOrderForSession(session)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng cho phiên Stripe: " + sessionId));

            if (!order.getUser().getId().equals(user.getId())) {
                throw new AccessDeniedException("Bạn không có quyền xác minh đơn hàng này");
            }

            if ("paid".equalsIgnoreCase(session.getPaymentStatus())) {
                log.info("Stripe session {} is PAID. Fulfilling order {}", sessionId, order.getOrderCode());
                return fulfillPaidSession(order, session);
            }

            return purchaseService.mapToOrderResponse(order);
        });
    }

    public void processWebhook(String payload, String sigHeader) {
        String webhookSecret = stripeConfig.getWebhookSecret();
        if (webhookSecret == null || webhookSecret.isBlank()) {
            // Never trust an unsigned payload: it would let anyone forge a "paid" event.
            log.error("Stripe webhook secret not configured, rejecting webhook");
            throw new IllegalStateException("Stripe webhook secret is not configured");
        }
        Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, webhookSecret);
        } catch (Exception e) {
            log.error("Stripe webhook verification failed: {}", e.getMessage());
            throw new IllegalArgumentException("Invalid webhook signature / payload: " + e.getMessage());
        }

        log.info("Received Stripe webhook event: {} ({})", event.getType(), event.getId());

        try {
            runInTransaction(() -> handleWebhookEvent(event));
        } catch (DataIntegrityViolationException duplicateError) {
            if (event.getId() != null
                    && processedWebhookEventRepository != null
                    && processedWebhookEventRepository.existsById(event.getId())) {
                log.info("Ignored concurrently duplicated Stripe webhook event {}", event.getId());
                return;
            }
            throw duplicateError;
        }
    }

    void handleWebhookEvent(Event event) {
        String eventId = event.getId();
        if (eventId != null && !eventId.isBlank() && processedWebhookEventRepository != null) {
            if (processedWebhookEventRepository.existsById(eventId)) {
                log.info("Skipping already processed Stripe webhook event {}", eventId);
                return;
            }
            processedWebhookEventRepository.saveAndFlush(
                    new ProcessedWebhookEvent(eventId, event.getType(), LocalDateTime.now()));
        }

        String eventType = event.getType();
        if ("checkout.session.completed".equals(eventType)) {
            extractSession(event).ifPresent(session -> {
                if ("paid".equalsIgnoreCase(session.getPaymentStatus())) {
                    findOrderForSession(session).ifPresent(order -> {
                        fulfillPaidSession(order, session);
                        log.info("Fulfilled order {} via Stripe webhook checkout.session.completed", order.getOrderCode());
                    });
                }
            });
            return;
        }

        if ("checkout.session.async_payment_succeeded".equals(eventType)) {
            extractSession(event).ifPresent(session -> findOrderForSession(session).ifPresent(order -> {
                fulfillPaidSession(order, session);
                log.info("Fulfilled order {} via Stripe webhook checkout.session.async_payment_succeeded", order.getOrderCode());
            }));
            return;
        }

        if ("checkout.session.expired".equals(eventType)) {
            extractSession(event).ifPresent(session -> findOrderForSession(session).ifPresent(order -> {
                if (order.getStatus() == OrderStatus.PENDING) {
                    order.setStatus(OrderStatus.EXPIRED);
                    order.setCompletedAt(LocalDateTime.now());
                    orderRepository.save(order);
                    log.info("Expired order {} via Stripe webhook checkout.session.expired", order.getOrderCode());
                }
            }));
            return;
        }

        if ("checkout.session.async_payment_failed".equals(eventType)) {
            extractSession(event).ifPresent(session -> findOrderForSession(session).ifPresent(order -> {
                markOrderFailed(order, session.getPaymentIntent() != null ? session.getPaymentIntent() : session.getId(),
                        "Thanh toán bất đồng bộ thất bại qua Stripe");
                log.info("Marked order {} as FAILED via Stripe webhook checkout.session.async_payment_failed", order.getOrderCode());
            }));
            return;
        }

        if ("payment_intent.payment_failed".equals(eventType)) {
            extractPaymentIntent(event).ifPresent(paymentIntent -> findOrderForPaymentIntent(paymentIntent).ifPresent(order -> {
                String failureMessage = paymentIntent.getLastPaymentError() != null
                        && paymentIntent.getLastPaymentError().getMessage() != null
                        ? paymentIntent.getLastPaymentError().getMessage()
                        : "Thanh toán thẻ thất bại qua Stripe";
                markOrderFailed(order, paymentIntent.getId(), failureMessage);
                log.info("Marked order {} as FAILED via Stripe webhook payment_intent.payment_failed", order.getOrderCode());
            }));
        }
    }

    private void markOrderFailed(Order order, String transactionId, String reason) {
        if (order.getStatus() != OrderStatus.PENDING) {
            return;
        }
        order.setStatus(OrderStatus.FAILED);
        order.setCompletedAt(LocalDateTime.now());
        if (transactionId != null && !transactionId.isBlank()) {
            order.setTransactionId(transactionId);
        }
        if (reason != null && !reason.isBlank()) {
            order.setNote(reason);
        }
        orderRepository.save(order);
    }

    /** Fulfills an order only if the paid Stripe session matches its amount, currency and plan. */
    OrderResponse fulfillPaidSession(Order order, Session session) {
        boolean amountMatches = session.getAmountTotal() != null && session.getAmountTotal().equals(order.getAmount());
        boolean currencyMatches = order.getCurrency() != null && order.getCurrency().equalsIgnoreCase(session.getCurrency());
        String planId = session.getMetadata() == null ? null : session.getMetadata().get("planId");
        boolean planMatches = order.getPlan() != null && order.getPlan().getId().toString().equals(planId);
        if (!amountMatches || !currencyMatches || !planMatches) {
            log.error("Stripe session {} does not match order {} (amount/currency/plan)", session.getId(), order.getOrderCode());
            throw new IllegalArgumentException("Phiên thanh toán không khớp với đơn hàng");
        }
        String paymentIntentId = session.getPaymentIntent();
        return purchaseService.fulfillOrder(order, paymentIntentId != null ? paymentIntentId : session.getId());
    }

    /** Validates redirect URLs against configured CORS origins/patterns to prevent open redirects. */
    String validateReturnUrl(String requestedUrl) {
        if (requestedUrl == null || requestedUrl.isBlank()) {
            String fallback = stripeConfig.getDefaultReturnUrl();
            return (fallback == null || fallback.isBlank()) ? FALLBACK_RETURN_URL : fallback.trim();
        }

        String trimmed = requestedUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Redirect URL is invalid");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if ((!"http".equals(scheme) && !"https".equals(scheme))
                || host.isBlank()
                || uri.getRawUserInfo() != null
                || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Redirect URL is not allowed");
        }

        int port = normalizePort(scheme, uri.getPort());
        if (!isAllowedOrigin(scheme, host, port)) {
            throw new IllegalArgumentException("Redirect URL origin is not allowed");
        }
        return trimmed;
    }

    private boolean isAllowedOrigin(String scheme, String host, int port) {
        List<String> origins = stripeConfig.getAllowedOrigins();
        if (origins != null) {
            for (String allowed : origins) {
                if (allowed == null || allowed.isBlank()) {
                    continue;
                }
                try {
                    URI allowedUri = URI.create(allowed.trim());
                    String allowedScheme = allowedUri.getScheme() == null ? "" : allowedUri.getScheme().toLowerCase(Locale.ROOT);
                    String allowedHost = allowedUri.getHost() == null ? "" : allowedUri.getHost().toLowerCase(Locale.ROOT);
                    int allowedPort = normalizePort(allowedScheme, allowedUri.getPort());
                    if (scheme.equals(allowedScheme) && host.equals(allowedHost) && port == allowedPort) {
                        return true;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed config entries
                }
            }
        }

        List<String> patterns = stripeConfig.getAllowedOriginPatterns();
        if (patterns != null) {
            for (String pattern : patterns) {
                if (pattern == null || pattern.isBlank()) {
                    continue;
                }
                String normalized = pattern.trim().toLowerCase(Locale.ROOT);
                if (normalized.contains("://*.")) {
                    int schemeEnd = normalized.indexOf("://*.");
                    String patternScheme = normalized.substring(0, schemeEnd);
                    String hostSuffix = normalized.substring(schemeEnd + 4); // starts with "."
                    int defaultPort = normalizePort(patternScheme, -1);
                    if (scheme.equals(patternScheme)
                            && port == defaultPort
                            && host.endsWith(hostSuffix)
                            && host.length() > hostSuffix.length()) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private int normalizePort(String scheme, int port) {
        if (port != -1) {
            return port;
        }
        return "https".equals(scheme) ? 443 : 80;
    }

    private String appendQuery(String url, String query) {
        return url + (url.contains("?") ? "&" : "?") + query;
    }

    private Order preparePendingOrder(User user, Long planId) {
        SubscriptionPlan plan = subscriptionPlanService.getPlanById(planId);
        if (!plan.isActive()) {
            throw new IllegalArgumentException("Gói đăng ký hiện không khả dụng");
        }
        PurchaseService.assertRoleMatchesPlan(user, plan);

        Optional<Order> existingPending = orderRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(
                user.getId(), OrderStatus.PENDING);
        Order order;
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(15);
        boolean reusable = existingPending.isPresent()
                && existingPending.get().getCreatedAt() != null
                && !existingPending.get().getCreatedAt().isBefore(threshold)
                && existingPending.get().getPlan() != null
                && existingPending.get().getPlan().getId().equals(plan.getId());
        if (reusable) {
            order = existingPending.get();
            order.setPaymentMethod("STRIPE");
            log.info("Reusing active pending order {} for Stripe checkout", order.getOrderCode());
        } else {
            if (existingPending.isPresent()) {
                Order oldOrder = existingPending.get();
                oldOrder.setStatus(OrderStatus.EXPIRED);
                oldOrder.setCompletedAt(LocalDateTime.now());
                orderRepository.save(oldOrder);
                log.info("Expired old order {} (stale or plan changed), creating new Stripe order", oldOrder.getOrderCode());
            }
            String orderCode = "ORD-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            order = Order.builder()
                    .orderCode(orderCode)
                    .user(user)
                    .plan(plan)
                    .amount(plan.getPrice())
                    .currency("VND")
                    .status(OrderStatus.PENDING)
                    .paymentMethod("STRIPE")
                    .note("Đăng ký gói " + plan.getName() + " qua Stripe Checkout")
                    .build();
        }
        return orderRepository.save(order);
    }

    private void attachSessionId(Long orderId, String sessionId) {
        orderRepository.findById(orderId).ifPresent(order -> {
            order.setTransactionId(sessionId);
            orderRepository.save(order);
        });
    }

    private Optional<Session> extractSession(Event event) {
        var deserializer = event.getDataObjectDeserializer();
        if (deserializer.getObject().isPresent() && deserializer.getObject().get() instanceof Session session) {
            return Optional.of(session);
        }
        return Optional.empty();
    }

    private Optional<PaymentIntent> extractPaymentIntent(Event event) {
        var deserializer = event.getDataObjectDeserializer();
        if (deserializer.getObject().isPresent() && deserializer.getObject().get() instanceof PaymentIntent paymentIntent) {
            return Optional.of(paymentIntent);
        }
        return Optional.empty();
    }

    private Optional<Order> findOrderForPaymentIntent(PaymentIntent paymentIntent) {
        String orderCode = paymentIntent.getMetadata() == null ? null : paymentIntent.getMetadata().get("orderCode");
        if (orderCode != null && !orderCode.isBlank()) {
            Optional<Order> byCode = orderRepository.findByOrderCode(orderCode);
            if (byCode.isPresent()) {
                return byCode;
            }
        }
        if (paymentIntent.getId() != null && !paymentIntent.getId().isBlank()) {
            return orderRepository.findByTransactionId(paymentIntent.getId());
        }
        return Optional.empty();
    }

    private Optional<Order> findOrderForSession(Session session) {
        String orderCode = session.getClientReferenceId();
        if (orderCode != null && !orderCode.isBlank()) {
            Optional<Order> byCode = orderRepository.findByOrderCode(orderCode);
            if (byCode.isPresent()) {
                return byCode;
            }
        }
        if (session.getId() != null && !session.getId().isBlank()) {
            return orderRepository.findByTransactionId(session.getId());
        }
        return Optional.empty();
    }

    private <T> T executeInTransaction(Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    private void runInTransaction(Runnable action) {
        if (transactionTemplate == null) {
            action.run();
            return;
        }
        transactionTemplate.executeWithoutResult(status -> action.run());
    }

    public String getPublicKey() {
        return stripeConfig.getPublicKey();
    }
}
