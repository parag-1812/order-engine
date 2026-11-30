package com.cloudkitchen.order_engine.inventory;

import com.cloudkitchen.order_engine.repository.InventoryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the @Version column on inventory really stops a lost update: a write
 * based on a stale read is rejected instead of silently overwriting stock that
 * another transaction already changed.
 */
@SpringBootTest
class OptimisticLockingIntegrationTest {

    /** Seeded row: kitchen 2, ingredient 2 (Cheese), 100 units. Not used by other tests. */
    private static final long INVENTORY_ID = 4L;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private TransactionTemplate tx;

    private int originalQuantity;

    @Test
    void staleWriteIsRejectedWhileFreshWritesSucceed() {
        // Request A reads the row (version N), then pauses.
        InventoryEntity staleCopy = inventoryRepository.findById(INVENTORY_ID).orElseThrow();
        originalQuantity = staleCopy.getAvailableQuantity();

        // Request B reads, reserves 1 unit and commits: version becomes N+1.
        tx.executeWithoutResult(status -> inventoryRepository.findById(INVENTORY_ID).orElseThrow().reduceQuantity(1));

        // Request A now writes based on its old read: rejected, not a lost update.
        staleCopy.reduceQuantity(1);
        assertThatThrownBy(() -> inventoryRepository.save(staleCopy))
                .isInstanceOf(OptimisticLockingFailureException.class);

        // Only B's reservation was applied.
        int now = inventoryRepository.findById(INVENTORY_ID).orElseThrow().getAvailableQuantity();
        assertThat(now).isEqualTo(originalQuantity - 1);
    }

    @AfterEach
    void restoreStock() {
        tx.executeWithoutResult(status -> {
            InventoryEntity row = inventoryRepository.findById(INVENTORY_ID).orElseThrow();
            row.increaseQuantity(originalQuantity - row.getAvailableQuantity());
        });
    }
}
