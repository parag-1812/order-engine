package com.cloudkitchen.order_engine.controller;

import com.cloudkitchen.order_engine.customer.CustomerEntity;
import com.cloudkitchen.order_engine.dto.CreateCustomOrderRequest;
import com.cloudkitchen.order_engine.dto.CreateOrderRequest;
import com.cloudkitchen.order_engine.dto.FavoriteRequest;
import com.cloudkitchen.order_engine.dto.OrderDetailsResponse;
import com.cloudkitchen.order_engine.dto.PageResponse;
import com.cloudkitchen.order_engine.dto.RateOrderRequest;
import com.cloudkitchen.order_engine.dto.OrderResponse;
import com.cloudkitchen.order_engine.dto.PaymentCreateResponse;
import com.cloudkitchen.order_engine.dto.VerifyPaymentRequest;
import com.cloudkitchen.order_engine.order.Order;
import com.cloudkitchen.order_engine.order.OrderStatus;
import com.cloudkitchen.order_engine.repository.CustomerRepository;
import com.cloudkitchen.order_engine.service.OrderService;
import com.cloudkitchen.order_engine.service.PaymentService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orderService;
    private final CustomerRepository customerRepository;
    private final PaymentService paymentService;
    private final RetryTemplate stockRetryTemplate;

    public OrderController(OrderService orderService,
                           CustomerRepository customerRepository,
                           PaymentService paymentService,
                           @Qualifier("stockRetryTemplate") RetryTemplate stockRetryTemplate) {
        this.orderService = orderService;
        this.customerRepository = customerRepository;
        this.paymentService = paymentService;
        this.stockRetryTemplate = stockRetryTemplate;
    }

    // ===============================
    // CREATE ORDER (USER ONLY)
    // ===============================
    @PostMapping
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<OrderResponse> createOrder(
            @RequestBody CreateOrderRequest request,
            Authentication authentication
    ) {

        Long customerId = resolveCustomerId(authentication);

        // Inventory rows carry a @Version. If another order changes the same stock
        // between our read and our write, the transaction fails with an optimistic
        // lock error; retry it in a fresh transaction (re-reading current stock)
        // before giving up with a 409.
        Order order = stockRetryTemplate.invoke(() -> orderService.createOrder(customerId, request));

        OrderResponse response = new OrderResponse(
                order.getKitchenId(),
                order.getStatus().name(),
                order.getTotalPrice(),
                order.getTotalPrepTime()
        );

        return ResponseEntity.ok(response);
    }

    // ===============================
    // CREATE CUSTOM (AI) ORDER (USER ONLY)
    // ===============================
    @PostMapping("/custom")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<OrderDetailsResponse> createCustomOrder(
            @RequestBody CreateCustomOrderRequest request,
            Authentication authentication
    ) {
        Long customerId = resolveCustomerId(authentication);
        return ResponseEntity.ok(orderService.createCustomOrder(customerId, request));
    }

    // ===============================
    // GET SINGLE ORDER
    // ===============================
    @GetMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('USER','KITCHEN')")
    public ResponseEntity<OrderDetailsResponse> getOrder(
            @PathVariable Long orderId,
            Authentication authentication
    ) {
        boolean isUser = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_USER"));
        if (isUser) {
            orderService.assertOwnedBy(orderId, resolveCustomerId(authentication));
        }
        return ResponseEntity.ok(orderService.getOrderById(orderId));
    }

    // ===============================
    // GET CUSTOMER ORDERS (USER ONLY)
    // ===============================
    @GetMapping("/customer")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<List<OrderDetailsResponse>> getOrdersByCustomer(
            Authentication authentication
    ) {

        Long customerId = resolveCustomerId(authentication);

        return ResponseEntity.ok(orderService.getOrdersByCustomer(customerId));
    }

    /** Paginated order history, newest first by default: ?page=0&size=20&sort=id,desc */
    @GetMapping("/customer/page")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<PageResponse<OrderDetailsResponse>> getOrdersByCustomerPaged(
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication authentication
    ) {
        Long customerId = resolveCustomerId(authentication);
        return ResponseEntity.ok(orderService.getOrdersByCustomer(customerId, pageable));
    }

    // ===============================
    // GET KITCHEN ORDERS
    // ===============================
    @GetMapping("/kitchen/{kitchenId}")
    @PreAuthorize("hasRole('KITCHEN')")
    public ResponseEntity<List<OrderDetailsResponse>> getOrdersByKitchen(
            @PathVariable Long kitchenId
    ) {
        return ResponseEntity.ok(orderService.getOrdersByKitchen(kitchenId));
    }

    /** Paginated kitchen queue; only the kitchen's owner can read it. */
    @GetMapping("/kitchen/{kitchenId}/page")
    @PreAuthorize("hasRole('KITCHEN')")
    public ResponseEntity<PageResponse<OrderDetailsResponse>> getOrdersByKitchenPaged(
            @PathVariable Long kitchenId,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable,
            Authentication authentication
    ) {
        orderService.assertKitchenOwnedBy(kitchenId, authentication.getName());
        return ResponseEntity.ok(orderService.getOrdersByKitchen(kitchenId, pageable));
    }

    // ===============================
    // UPDATE STATUS (KITCHEN ONLY)
    // ===============================
    @PatchMapping("/{orderId}/status")
    @PreAuthorize("hasRole('KITCHEN')")
    public ResponseEntity<String> updateStatus(
            @PathVariable Long orderId,
            @RequestParam OrderStatus status
    ) {
        orderService.updateOrderStatus(orderId, status);
        return ResponseEntity.ok("Order status updated to " + status);
    }

    // ===============================
    // CANCEL ORDER (USER ONLY)
    // ===============================
    @PatchMapping("/{orderId}/cancel")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<String> cancelOrder(
            @PathVariable Long orderId,
            Authentication authentication
    ) {
        requireOwner(orderId, authentication);
        // Cancelling restores stock, so it can race with new orders the same way.
        stockRetryTemplate.invoke(() -> orderService.cancelOrder(orderId));
        return ResponseEntity.ok("Order cancelled successfully");
    }

    // ===============================
    // PAYMENTS (USER ONLY)
    // ===============================
    @PostMapping("/{orderId}/pay")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<PaymentCreateResponse> createPayment(
            @PathVariable Long orderId,
            Authentication authentication
    ) {
        requireOwner(orderId, authentication);
        return ResponseEntity.ok(paymentService.createPayment(orderId));
    }

    @PostMapping("/{orderId}/pay/verify")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<OrderDetailsResponse> verifyPayment(
            @PathVariable Long orderId,
            @RequestBody VerifyPaymentRequest request,
            Authentication authentication
    ) {
        requireOwner(orderId, authentication);
        paymentService.verifyAndMarkPaid(orderId, request);
        return ResponseEntity.ok(orderService.getOrderById(orderId));
    }

    // ===============================
    // RATINGS / FAVOURITES / REORDER (USER ONLY)
    // ===============================
    @PatchMapping("/{orderId}/rating")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<OrderDetailsResponse> rateOrder(
            @PathVariable Long orderId,
            @RequestBody RateOrderRequest request,
            Authentication authentication
    ) {
        requireOwner(orderId, authentication);
        return ResponseEntity.ok(orderService.rateOrder(orderId, request.getRating(), request.getReview()));
    }

    @PatchMapping("/{orderId}/favorite")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<OrderDetailsResponse> setFavorite(
            @PathVariable Long orderId,
            @RequestBody FavoriteRequest request,
            Authentication authentication
    ) {
        requireOwner(orderId, authentication);
        return ResponseEntity.ok(orderService.setFavorite(orderId, request.isFavorite()));
    }

    @PostMapping("/{orderId}/reorder")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<OrderDetailsResponse> reorder(
            @PathVariable Long orderId,
            Authentication authentication
    ) {
        Long customerId = resolveCustomerId(authentication);
        orderService.assertOwnedBy(orderId, customerId);
        return ResponseEntity.ok(orderService.reorder(orderId, customerId));
    }

    // ===============================
    // PRIVATE HELPER METHODS
    // ===============================
    /** 403 unless the order belongs to the authenticated customer. */
    private void requireOwner(Long orderId, Authentication authentication) {
        orderService.assertOwnedBy(orderId, resolveCustomerId(authentication));
    }

    private Long resolveCustomerId(Authentication authentication) {

        String username = authentication.getName();

        CustomerEntity customer = customerRepository
                .findByUsername(username)
                .orElseGet(() ->
                        customerRepository.save(new CustomerEntity(username))
                );

        return customer.getId();
    }
}
