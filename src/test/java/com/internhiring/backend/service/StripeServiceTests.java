package com.internhiring.backend.service;

import com.internhiring.backend.config.StripeConfig;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.stripe.model.checkout.Session;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StripeServiceTests {

    private final StripeConfig stripeConfig = mock(StripeConfig.class);
    private final PurchaseService purchaseService = mock(PurchaseService.class);
    private final StripeService service = new StripeService(stripeConfig, null, null, purchaseService);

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

    private static Session paidSession(long amount, String planId) {
        Session session = new Session();
        session.setId("cs_test");
        session.setAmountTotal(amount);
        session.setCurrency("vnd");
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
