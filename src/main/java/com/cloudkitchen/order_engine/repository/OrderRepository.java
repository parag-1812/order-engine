package com.cloudkitchen.order_engine.repository;

import com.cloudkitchen.order_engine.order.OrderEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    Optional<OrderEntity> findById(Long id);
    List<OrderEntity> findByCustomerId(Long customerId);
    List<OrderEntity> findByKitchenId(Long kitchenId);

    // Paginated variants: LIMIT/OFFSET plus a count query, backed by the
    // customer_id / kitchen_id indexes (see db/migration V2).
    Page<OrderEntity> findByCustomerId(Long customerId, Pageable pageable);
    Page<OrderEntity> findByKitchenId(Long kitchenId, Pageable pageable);
}
