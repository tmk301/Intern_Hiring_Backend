package com.internhiring.backend.repository;

import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {
    Optional<Order> findByOrderCode(String orderCode);

    /** Row-locks the order so concurrent webhook and verify-session calls fulfill it only once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") Long id);
    Optional<Order> findByTransactionId(String transactionId);
    Optional<Order> findFirstByUserIdAndStatusOrderByCreatedAtDesc(Long userId, OrderStatus status);
    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Order> findByStatus(OrderStatus status);
    List<Order> findAllByStatusAndCreatedAtBefore(OrderStatus status, java.time.LocalDateTime time);
    List<Order> findAllByOrderByCreatedAtDesc();

    @Modifying
    @Query("DELETE FROM Order o WHERE o.status IN :statuses AND o.createdAt < :cutoff AND NOT EXISTS (SELECT 1 FROM UserSubscription us WHERE us.order = o)")
    int deleteStaleUnreferencedOrders(@Param("statuses") Collection<OrderStatus> statuses, @Param("cutoff") LocalDateTime cutoff);
}
