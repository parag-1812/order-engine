package com.cloudkitchen.order_engine.controller;

import com.cloudkitchen.order_engine.config.RetryConfig;
import com.cloudkitchen.order_engine.customer.CustomerEntity;
import com.cloudkitchen.order_engine.dto.CreateOrderRequest;
import com.cloudkitchen.order_engine.dto.OrderResponse;
import com.cloudkitchen.order_engine.order.Order;
import com.cloudkitchen.order_engine.repository.CustomerRepository;
import com.cloudkitchen.order_engine.service.OrderService;
import com.cloudkitchen.order_engine.service.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The retry wraps the transactional service call, so each attempt runs in a new
 * transaction. Only optimistic-lock conflicts are retried.
 */
class OrderControllerRetryTest {

    private OrderService orderService;
    private OrderController controller;
    private final Authentication alice = new UsernamePasswordAuthenticationToken("alice", null);
    private final CreateOrderRequest request = new CreateOrderRequest();

    @BeforeEach
    void setUp() {
        orderService = mock(OrderService.class);
        CustomerRepository customers = mock(CustomerRepository.class);
        when(customers.findByUsername("alice")).thenReturn(Optional.of(new CustomerEntity("alice")));
        controller = new OrderController(orderService, customers, mock(PaymentService.class),
                new RetryConfig().stockRetryTemplate());
    }

    private static ObjectOptimisticLockingFailureException lockConflict() {
        return new ObjectOptimisticLockingFailureException("InventoryEntity", 1L);
    }

    @Test
    void createOrderSucceedsAfterTransientLockConflicts() {
        when(orderService.createOrder(any(), any()))
                .thenThrow(lockConflict())
                .thenThrow(lockConflict())
                .thenReturn(new Order(1L));

        ResponseEntity<OrderResponse> response = controller.createOrder(request, alice);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        verify(orderService, times(3)).createOrder(any(), any());
    }

    @Test
    void createOrderGivesUpAfterMaxRetriesWithTheLockException() {
        when(orderService.createOrder(any(), any())).thenThrow(lockConflict());

        assertThatThrownBy(() -> controller.createOrder(request, alice))
                .isInstanceOf(OptimisticLockingFailureException.class);
        verify(orderService, times(4)).createOrder(any(), any()); // 1 attempt + 3 retries
    }

    @Test
    void businessErrorsAreNotRetried() {
        when(orderService.createOrder(any(), any()))
                .thenThrow(new IllegalStateException("No suitable kitchen found for this order"));

        assertThatThrownBy(() -> controller.createOrder(request, alice))
                .isInstanceOf(IllegalStateException.class);
        verify(orderService, times(1)).createOrder(any(), any());
    }

    @Test
    void cancelOrderIsRetriedOnLockConflict() {
        doThrow(lockConflict()).doNothing().when(orderService).cancelOrder(7L);

        ResponseEntity<String> response = controller.cancelOrder(7L, alice);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        verify(orderService, times(2)).cancelOrder(7L);
    }
}
