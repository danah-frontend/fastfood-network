package org.fastfood.inventory.application;

import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.fastfood.inventory.application.InventoryRepository.MovementKind;
import org.fastfood.inventory.domain.InventoryProduct;
import org.fastfood.inventory.domain.StockRejected;
import org.fastfood.shared.RestaurantCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReceiveStock {
    private final InventoryRepository inventory;
    private final InventoryBalances balances;
    private final RestaurantCalendar calendar;

    ReceiveStock(InventoryRepository inventory, InventoryBalances balances, RestaurantCalendar calendar) {
        this.inventory = inventory;
        this.balances = balances;
        this.calendar = calendar;
    }

    @Transactional
    public void receive(List<StockReceipt> receipts) {
        LocalDate date = calendar.today();
        // All multi-product stock operations acquire locks in product-code order.
        var byProduct = receipts.stream().collect(Collectors.groupingBy(
                StockReceipt::productCode, TreeMap::new, Collectors.toList()));
        for (var entry : byProduct.entrySet()) {
            InventoryProduct product = balances.lockProduct(entry.getKey());
            boolean changed = false;
            for (StockReceipt receipt : entry.getValue()) {
                if (inventory.received(receipt.sourceLineId())) {
                    continue;
                }
                if (receipt.expiresOn().isBefore(date)) {
                    throw new StockRejected("Партия просрочена. Проверьте поставку повторно.");
                }
                UUID batchId = UUID.randomUUID();
                if (inventory.insertBatch(batchId, receipt)) {
                    inventory.recordMovement(batchId, MovementKind.RECEIVED, receipt.quantity());
                    changed = true;
                }
            }
            balances.refresh(product, date, changed);
        }
    }
}
