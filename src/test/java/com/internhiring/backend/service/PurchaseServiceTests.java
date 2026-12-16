package com.internhiring.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

class PurchaseServiceTests {

    private final PurchaseService service = new PurchaseService(null, null, null, null);

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Asia/Ho_Chi_Minh", "America/New_York"})
    void exposesAnAbsoluteFifteenMinuteDeadlineInEveryServerTimeZone(String zone) throws Exception {
        TimeZone originalZone = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(zone));
            Instant createdAt = Instant.parse("2026-11-09T10:00:00Z");
            Order order = Order.builder()
                    .orderCode("ORDER-DEADLINE-TEST")
                    .status(OrderStatus.PENDING)
                    .createdAt(LocalDateTime.ofInstant(createdAt, ZoneId.systemDefault()))
                    .build();

            var response = service.mapToOrderResponse(order);
            assertThat(response.getExpiresAt()).isEqualTo(Instant.parse("2026-11-09T10:15:00Z"));

            ObjectMapper mapper = new ObjectMapper().findAndRegisterModules()
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
            var json = mapper.readTree(mapper.writeValueAsString(response));
            assertThat(json.get("expiresAt").asText()).isEqualTo("2026-11-09T10:15:00Z");
        } finally {
            TimeZone.setDefault(originalZone);
        }
    }

    @Test
    void rejectsSimulatedPaymentWhenSimulationIsDisabled() {
        var request = new com.internhiring.backend.dto.SimulatePaymentRequest();

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> service.simulatePayment(new com.internhiring.backend.entity.User(), request))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void omitsTheDeadlineWhenAnOrderHasNoCreationTime() {
        assertThat(service.mapToOrderResponse(Order.builder().build()).getExpiresAt()).isNull();
    }
}
