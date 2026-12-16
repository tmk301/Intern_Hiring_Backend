package com.internhiring.backend.service;

import com.internhiring.backend.dto.CreateOrderRequest;
import com.internhiring.backend.dto.OrderResponse;
import com.internhiring.backend.dto.SimulatePaymentRequest;
import com.internhiring.backend.dto.UserSubscriptionResponse;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.entity.SubscriptionStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.UserSubscription;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.UserSubscriptionRepository;
import com.internhiring.backend.util.Translator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PurchaseService {

    private static final long ORDER_HOLD_MINUTES = 15;

    private final OrderRepository orderRepository;
    private final UserSubscriptionRepository userSubscriptionRepository;
    private final SubscriptionPlanService subscriptionPlanService;
    private final UserRepository userRepository;

    /** Mock payments grant real membership, so they must stay disabled outside local development. */
    @Value("${payment.simulation.enabled:false}")
    private boolean simulationEnabled;

    @Transactional
    public OrderResponse createOrder(User user, CreateOrderRequest request) {
        SubscriptionPlan plan = subscriptionPlanService.getPlanById(request.getPlanId());
        if (!plan.isActive()) {
            throw new IllegalArgumentException("Gói đăng ký hiện không khả dụng");
        }
        assertRoleMatchesPlan(user, plan);

        // Reuse existing PENDING order if user already has one and not expired (within 15 minutes)
        Optional<Order> existingPending = orderRepository.findFirstByUserIdAndStatusOrderByCreatedAtDesc(
                user.getId(), OrderStatus.PENDING);
        if (existingPending.isPresent()) {
            Order order = existingPending.get();
            LocalDateTime threshold = LocalDateTime.now().minusMinutes(ORDER_HOLD_MINUTES);
            boolean samePlan = order.getPlan() != null && order.getPlan().getId().equals(plan.getId());
            // A different plan gets a fresh order so a price already shown or paid can never be swapped.
            if (!samePlan || (order.getCreatedAt() != null && order.getCreatedAt().isBefore(threshold))) {
                order.setStatus(OrderStatus.EXPIRED);
                order.setCompletedAt(LocalDateTime.now());
                orderRepository.save(order);
                log.info("Order {} expired or plan changed, creating a fresh one", order.getOrderCode());
            } else {
                if (request.getPaymentMethod() != null) {
                    order.setPaymentMethod(request.getPaymentMethod());
                }
                order.setNote("Đăng ký gói " + plan.getName());
                Order updated = orderRepository.save(order);
                log.info("Reusing active pending order {} for user {}", updated.getOrderCode(), user.getEmail());
                return mapToOrderResponse(updated);
            }
        }

        String orderCode = "ORD-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        Order order = Order.builder()
                .orderCode(orderCode)
                .user(user)
                .plan(plan)
                .amount(plan.getPrice())
                .currency("VND")
                .status(OrderStatus.PENDING)
                .paymentMethod(request.getPaymentMethod() != null ? request.getPaymentMethod() : "MOCK_SANDBOX")
                .note("Đăng ký gói " + plan.getName())
                .build();

        Order saved = orderRepository.save(order);
        log.info("Created order {} for user {}", saved.getOrderCode(), user.getEmail());
        return mapToOrderResponse(saved);
    }

    @Transactional
    public OrderResponse simulatePayment(User currentUser, SimulatePaymentRequest request) {
        if (!simulationEnabled) {
            throw new org.springframework.security.access.AccessDeniedException("Thanh toán giả lập đã bị tắt");
        }
        Order order = orderRepository.findByOrderCode(request.getOrderCode())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng với mã: " + request.getOrderCode()));

        // Verify ownership
        if (!order.getUser().getId().equals(currentUser.getId()) && currentUser.getRole() != Role.ADMIN) {
            throw new org.springframework.security.access.AccessDeniedException("Bạn không có quyền thao tác trên đơn hàng này");
        }

        if (order.getStatus() != OrderStatus.PENDING) {
            return mapToOrderResponse(order);
        }

        if (!request.isSuccess()) {
            order.setStatus(OrderStatus.FAILED);
            order.setCompletedAt(LocalDateTime.now());
            Order updated = orderRepository.save(order);
            log.info("Order {} marked as FAILED via simulation", order.getOrderCode());
            return mapToOrderResponse(updated);
        }

        // Handle success
        return fulfillOrder(order, "SIM-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase());
    }

    @Transactional
    public OrderResponse fulfillOrder(Order unlockedOrder, String transactionId) {
        Order order = orderRepository.findByIdForUpdate(unlockedOrder.getId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng: " + unlockedOrder.getOrderCode()));
        if (order.getStatus() == OrderStatus.COMPLETED) {
            return mapToOrderResponse(order);
        }

        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(LocalDateTime.now());
        if (transactionId != null && !transactionId.isBlank()) {
            order.setTransactionId(transactionId);
        }
        Order completedOrder = orderRepository.save(order);

        // Fulfill subscription
        User user = order.getUser();
        SubscriptionPlan plan = order.getPlan();
        LocalDateTime now = LocalDateTime.now();
        boolean upgradingCandidateToPartner = user.getRole() == Role.CANDIDATE
                && plan != null
                && plan.getTargetRole() == Role.RECRUITER;

        LocalDateTime startDate = now;
        if (upgradingCandidateToPartner) {
            // Do not stack cheap Candidate plan duration onto an Enterprise Partner subscription.
            List<UserSubscription> existingSubs = userSubscriptionRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
            for (UserSubscription existing : existingSubs) {
                if (existing.getStatus() == SubscriptionStatus.ACTIVE
                        && existing.getPlan() != null
                        && existing.getPlan().getTargetRole() == Role.CANDIDATE) {
                    existing.setStatus(SubscriptionStatus.EXPIRED);
                    userSubscriptionRepository.save(existing);
                }
            }
            user.setRole(Role.RECRUITER);
        } else if (user.hasActiveMembership(now)) {
            startDate = user.getMemberExpireAt();
        }
        LocalDateTime endDate = startDate.plusDays(plan.getDurationDays());

        UserSubscription subscription = UserSubscription.builder()
                .user(user)
                .plan(plan)
                .order(completedOrder)
                .startDate(startDate)
                .endDate(endDate)
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(false)
                .build();
        userSubscriptionRepository.save(subscription);

        // Update User member flag (and upgraded RECRUITER role if applicable)
        user.setMember(true);
        user.setMemberExpireAt(endDate);
        userRepository.save(user);

        log.info("Fulfilled subscription for user {} (role={}). Active until {}", user.getEmail(), user.getRole(), endDate);
        return mapToOrderResponse(completedOrder);
    }

    @Transactional
    public OrderResponse cancelOrder(User user, String orderCode) {
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy đơn hàng: " + orderCode));

        if (!order.getUser().getId().equals(user.getId()) && user.getRole() != Role.ADMIN) {
            throw new org.springframework.security.access.AccessDeniedException("Bạn không có quyền hủy đơn hàng này");
        }

        if (order.getStatus() == OrderStatus.PENDING) {
            order.setStatus(OrderStatus.CANCELLED);
            order.setCompletedAt(LocalDateTime.now());
            Order updated = orderRepository.save(order);
            log.info("Order {} cancelled by user {}", orderCode, user.getEmail());
            return mapToOrderResponse(updated);
        }

        return mapToOrderResponse(order);
    }

    @Transactional
    public List<OrderResponse> getUserOrders(User user) {
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(ORDER_HOLD_MINUTES);
        List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(user.getId());

        for (Order order : orders) {
            if (order.getStatus() == OrderStatus.PENDING && order.getCreatedAt() != null && order.getCreatedAt().isBefore(threshold)) {
                order.setStatus(OrderStatus.EXPIRED);
                order.setCompletedAt(LocalDateTime.now());
                orderRepository.save(order);
            }
        }

        return orders.stream()
                .map(this::mapToOrderResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public UserSubscriptionResponse getCurrentSubscription(User user) {
        return userSubscriptionRepository.findTopByUserIdAndStatusOrderByEndDateDesc(user.getId(), SubscriptionStatus.ACTIVE)
                .map(sub -> UserSubscriptionResponse.builder()
                        .id(sub.getId())
                        .planCode(sub.getPlan().getCode())
                        .planName(sub.getPlan().getName())
                        .billingCycle(sub.getPlan().getBillingCycle().name())
                        .targetRole(sub.getPlan().getTargetRole())
                        .startDate(sub.getStartDate())
                        .endDate(sub.getEndDate())
                        .status(sub.getStatus())
                        .active(sub.getStatus() == SubscriptionStatus.ACTIVE && sub.getEndDate().isAfter(LocalDateTime.now()))
                        .build())
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getAllOrders() {
        return orderRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::mapToOrderResponse)
                .collect(Collectors.toList());
    }

    public static void assertRoleMatchesPlan(User user, SubscriptionPlan plan) {
        if (user == null || plan == null || plan.getTargetRole() == null || user.getRole() == null) {
            return;
        }
        // Candidates may purchase Candidate plans OR upgrade to Enterprise Partner plans (which activates RECRUITER role).
        if (user.getRole() == Role.CANDIDATE
                && (plan.getTargetRole() == Role.CANDIDATE || plan.getTargetRole() == Role.RECRUITER)) {
            return;
        }
        if (user.getRole() == Role.RECRUITER && plan.getTargetRole() == Role.RECRUITER) {
            return;
        }
        throw new IllegalArgumentException(Translator.toLocale("error.plan_role_mismatch"));
    }

    public OrderResponse mapToOrderResponse(Order order) {
        return OrderResponse.builder()
                .id(order.getId())
                .orderCode(order.getOrderCode())
                .planId(order.getPlan() != null ? order.getPlan().getId() : null)
                .planName(order.getPlan() != null ? order.getPlan().getName() : null)
                .amount(order.getAmount())
                .currency(order.getCurrency())
                .status(order.getStatus())
                .paymentMethod(order.getPaymentMethod())
                .transactionId(order.getTransactionId())
                .createdAt(order.getCreatedAt())
                .expiresAt(order.getCreatedAt() == null ? null : order.getCreatedAt()
                        .plusMinutes(ORDER_HOLD_MINUTES).atZone(ZoneId.systemDefault()).toInstant())
                .completedAt(order.getCompletedAt())
                .build();
    }
}
