package com.internhiring.backend.service;

import com.internhiring.backend.config.StripeConfig;
import com.internhiring.backend.dto.CreateStripeSessionRequest;
import com.internhiring.backend.dto.OrderResponse;
import com.internhiring.backend.dto.StripeSessionResponse;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.OrderRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class StripeService {

    private final StripeConfig stripeConfig;
    private final SubscriptionPlanService subscriptionPlanService;
    private final OrderRepository orderRepository;
    private final PurchaseService purchaseService;

    @Transactional
    public StripeSessionResponse createCheckoutSession(User user, CreateStripeSessionRequest request) throws StripeException {
        SubscriptionPlan plan = subscriptionPlanService.getPlanById(request.getPlanId());
        if (!plan.isActive()) {
            throw new IllegalArgumentException("Gói đăng ký hiện không khả dụng");
        }

        // Reuse existing PENDING order if user already has one and not expired (within 15 minutes)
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
            // Only same-plan orders are reused, so the amount of an earlier session can never be swapped.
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
        Order savedOrder = orderRepository.save(order);
        String orderCode = savedOrder.getOrderCode();

        String successUrl = (request.getSuccessUrl() != null && !request.getSuccessUrl().isBlank())
                ? (request.getSuccessUrl() + (request.getSuccessUrl().contains("?") ? "&" : "?") + "session_id={CHECKOUT_SESSION_ID}&order_code=" + orderCode)
                : ("http://localhost:5173/purchase?session_id={CHECKOUT_SESSION_ID}&order_code=" + orderCode);

        String cancelUrl = (request.getCancelUrl() != null && !request.getCancelUrl().isBlank())
                ? (request.getCancelUrl() + (request.getCancelUrl().contains("?") ? "&" : "?") + "status=cancelled&order_code=" + orderCode)
                : ("http://localhost:5173/purchase?status=cancelled&order_code=" + orderCode);

        SessionCreateParams.Builder paramsBuilder = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setCustomerEmail(user.getEmail())
                .setClientReferenceId(orderCode)
                .putMetadata("orderCode", orderCode)
                .putMetadata("userId", user.getId().toString())
                .putMetadata("planId", plan.getId().toString())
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
                                                                .setName("InternHiring Member - " + plan.getName())
                                                                .setDescription("Gói thành viên " + plan.getDurationDays() + " ngày với quyền lợi đặc quyền")
                                                                .build()
                                                )
                                                .build()
                                )
                                .build()
                );

        Session session = Session.create(paramsBuilder
                // Stripe's minimum lifetime; bounds how long after the order hold a payment can still land.
                .setExpiresAt(java.time.Instant.now().plus(java.time.Duration.ofMinutes(30)).getEpochSecond())
                .build());

        savedOrder.setTransactionId(session.getId());
        orderRepository.save(savedOrder);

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

    @Transactional
    public OrderResponse verifySession(User user, String sessionId) throws StripeException {
        Session session = Session.retrieve(sessionId);
        String orderCode = session.getClientReferenceId();

        Order order = null;
        if (orderCode != null && !orderCode.isBlank()) {
            order = orderRepository.findByOrderCode(orderCode).orElse(null);
        }
        if (order == null) {
            order = orderRepository.findByTransactionId(sessionId)
                    .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng cho phiên Stripe: " + sessionId));
        }

        if ("paid".equalsIgnoreCase(session.getPaymentStatus())) {
            if (!order.getUser().getId().equals(user.getId())) {
                throw new org.springframework.security.access.AccessDeniedException("Bạn không có quyền xác minh đơn hàng này");
            }
            log.info("Stripe session {} is PAID. Fulfilling order {}", sessionId, order.getOrderCode());
            return fulfillPaidSession(order, session);
        }

        return purchaseService.mapToOrderResponse(order);
    }

    @Transactional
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

        log.info("Received Stripe webhook event: {}", event.getType());

        if ("checkout.session.completed".equals(event.getType())) {
            var dataObjectDeserializer = event.getDataObjectDeserializer();
            if (dataObjectDeserializer.getObject().isPresent()) {
                Session session = (Session) dataObjectDeserializer.getObject().get();
                if ("paid".equalsIgnoreCase(session.getPaymentStatus())) {
                    String orderCode = session.getClientReferenceId();
                    if (orderCode != null) {
                        orderRepository.findByOrderCode(orderCode).ifPresent(order -> {
                            fulfillPaidSession(order, session);
                            log.info("Fulfilled order {} via Stripe webhook checkout.session.completed", orderCode);
                        });
                    }
                }
            }
        }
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

    public String getPublicKey() {
        return stripeConfig.getPublicKey();
    }
}
