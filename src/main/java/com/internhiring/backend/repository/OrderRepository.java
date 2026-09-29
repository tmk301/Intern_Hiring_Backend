package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByOrderCode(String orderCode);
    Optional<Order> findByTransactionId(String transactionId);
    Optional<Order> findFirstByUserIdAndStatusOrderByCreatedAtDesc(Long userId, OrderStatus status);
    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Order> findByStatus(OrderStatus status);
    List<Order> findAllByStatusAndCreatedAtBefore(OrderStatus status, java.time.LocalDateTime time);
    List<Order> findAllByOrderByCreatedAtDesc();
}
