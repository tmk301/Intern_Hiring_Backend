package com.internhiring.backend.service;

import com.internhiring.backend.config.StripeConfig;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.ProcessedWebhookEventRepository;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.checkout.Session;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StripeServiceTests {

    private final StripeConfig stripeConfig = mock(StripeConfig.class);
    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final ProcessedWebhookEventRepository processedWebhookEventRepository = mock(ProcessedWebhookEventRepository.class);
    private final PurchaseService purchaseService = mock(PurchaseService.class);
    private final StripeService service = new StripeService(
            stripeConfig, null, orderRepository, processedWebhookEventRepository, purchaseService, null);

    @Test
    void rejectsWebhookWhenSecretIsNotConfigured() {
        when(stripeConfig.getWebhookSecret()).thenReturn("");

        assertThatThrownBy(() -> service.processWebhook("{\"type\":\"checkout.session.completed\"}", null))
                .isInstanceOf(IllegalStateException.class);
        verify(purchaseService, never()).fulfillOrder(any(), anyString());
    }

    @Test
    void refusesToFulfillWhenPaidSessionIsForADifferentPlan() {
        Session session = paidSession(99_000L, "1");
        Order order = order(2L, 990_000L);

        assertThatThrownBy(() -> service.fulfillPaidSession(order, session))
                .isInstanceOf(IllegalArgumentException.class);
        verify(purchaseService, never()).fulfillOrder(any(), any());
    }

    @Test
    void fulfillsWhenPaidSessionMatchesOrder() {
        Session session = paidSession(99_000L, "1");
        Order order = order(1L, 99_000L);

        service.fulfillPaidSession(order, session);

        verify(purchaseService).fulfillOrder(order, "pi_test");
    }

    @Test
    void skipsDuplicateWebhookEventById() {
        Event event = mockEvent("evt_dup", "checkout.session.completed", paidSession(99_000L, "1"));
        when(processedWebhookEventRepository.existsById("evt_dup")).thenReturn(true);

        service.handleWebhookEvent(event);

        verify(processedWebhookEventRepository, never()).saveAndFlush(any());
        verify(purchaseService, never()).fulfillOrder(any(), anyString());
    }

    @Test
    void fulfillsOrderOnAsyncPaymentSucceededWebhook() {
        Session session = paidSession(99_000L, "1");
        session.setClientReferenceId("ORD-TEST");
        Order order = order(1L, 99_000L);
        Event event = mockEvent("evt_async_1", "checkout.session.async_payment_succeeded", session);

        when(processedWebhookEventRepository.existsById("evt_async_1")).thenReturn(false);
        when(orderRepository.findByOrderCode("ORD-TEST")).thenReturn(Optional.of(order));

        service.handleWebhookEvent(event);

        verify(processedWebhookEventRepository).saveAndFlush(any());
        verify(purchaseService).fulfillOrder(order, "pi_test");
    }

    @Test
    void expiresPendingOrderOnSessionExpiredWebhook() {
        Session session = paidSession(99_000L, "1");
        session.setClientReferenceId("ORD-TEST");
        Order order = order(1L, 99_000L);
        order.setStatus(OrderStatus.PENDING);
        Event event = mockEvent("evt_exp_1", "checkout.session.expired", session);

        when(processedWebhookEventRepository.existsById("evt_exp_1")).thenReturn(false);
        when(orderRepository.findByOrderCode("ORD-TEST")).thenReturn(Optional.of(order));

        service.handleWebhookEvent(event);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.EXPIRED);
        assertThat(order.getCompletedAt()).isNotNull();
        verify(orderRepository).save(order);
        verify(purchaseService, never()).fulfillOrder(any(), anyString());
    }

    @Test
    void validatesReturnUrlAgainstAllowedOriginsAndPatterns() {
        when(stripeConfig.getAllowedOrigins()).thenReturn(List.of("http://localhost:5173"));
        when(stripeConfig.getAllowedOriginPatterns()).thenReturn(List.of("https://*.vercel.app"));
        when(stripeConfig.getDefaultReturnUrl()).thenReturn("http://localhost:5173/purchase");

        assertThat(service.validateReturnUrl(null)).isEqualTo("http://localhost:5173/purchase");
        assertThat(service.validateReturnUrl("http://localhost:5173/purchase")).isEqualTo("http://localhost:5173/purchase");
        assertThat(service.validateReturnUrl("https://app.vercel.app/purchase")).isEqualTo("https://app.vercel.app/purchase");

        assertThatThrownBy(() -> service.validateReturnUrl("https://evil.com/phish"))
                .isInstanceOf(IllegalArgumentException.class);
        String spoofedUserInfoUrl = String.format("https://%s@%s/phish", "localhost:5173", "evil.com");
        assertThatThrownBy(() -> service.validateReturnUrl(spoofedUserInfoUrl))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.validateReturnUrl("javascript:alert(1)"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Event mockEvent(String id, String type, Session session) {
        Event event = mock(Event.class);
        EventDataObjectDeserializer deserializer = mock(EventDataObjectDeserializer.class);
        when(event.getId()).thenReturn(id);
        when(event.getType()).thenReturn(type);
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);
        when(deserializer.getObject()).thenReturn(Optional.of(session));
        return event;
    }

    private static Session paidSession(long amount, String planId) {
        Session session = new Session();
        session.setId("cs_test");
        session.setAmountTotal(amount);
        session.setCurrency("vnd");
        session.setPaymentStatus("paid");
        session.setMetadata(Map.of("planId", planId));
        session.setPaymentIntent("pi_test");
        return session;
    }

    private static Order order(long planId, long amount) {
        SubscriptionPlan plan = new SubscriptionPlan();
        plan.setId(planId);
        return Order.builder().orderCode("ORD-TEST").plan(plan).amount(amount).currency("VND").build();
    }
}
