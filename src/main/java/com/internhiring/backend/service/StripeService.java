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
        if (existingPending.isPresent() && existingPending.get().getCreatedAt() != null && !existingPending.get().getCreatedAt().isBefore(threshold)) {
            order = existingPending.get();
            order.setPlan(plan);
            order.setAmount(plan.getPrice());
            order.setCurrency("VND");
            order.setPaymentMethod("STRIPE");
            order.setNote("Đăng ký gói " + plan.getName() + " qua Stripe Checkout");
            log.info("Reusing active pending order {} for Stripe checkout", order.getOrderCode());
        } else {
            if (existingPending.isPresent() && existingPending.get().getCreatedAt() != null && existingPending.get().getCreatedAt().isBefore(threshold)) {
                Order oldOrder = existingPending.get();
                oldOrder.setStatus(OrderStatus.EXPIRED);
                oldOrder.setCompletedAt(LocalDateTime.now());
                orderRepository.save(oldOrder);
                log.info("Expired old order {}, creating new Stripe order", oldOrder.getOrderCode());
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

        Session session = Session.create(paramsBuilder.build());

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
            String paymentIntentId = session.getPaymentIntent();
            log.info("Stripe session {} is PAID. Fulfilling order {}", sessionId, order.getOrderCode());
            return purchaseService.fulfillOrder(order, paymentIntentId != null ? paymentIntentId : session.getId());
        }

        return purchaseService.mapToOrderResponse(order);
    }

    @Transactional
    public void processWebhook(String payload, String sigHeader) {
        Event event;
        try {
            if (stripeConfig.getWebhookSecret() != null && !stripeConfig.getWebhookSecret().isBlank()) {
                event = Webhook.constructEvent(payload, sigHeader, stripeConfig.getWebhookSecret());
            } else {
                log.warn("Stripe webhook secret not configured, deserializing raw event");
                event = com.stripe.net.ApiResource.GSON.fromJson(payload, Event.class);
            }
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
                            purchaseService.fulfillOrder(order, session.getPaymentIntent());
                            log.info("Fulfilled order {} via Stripe webhook checkout.session.completed", orderCode);
                        });
                    }
                }
            }
        }
    }

    public String getPublicKey() {
        return stripeConfig.getPublicKey();
    }
}
