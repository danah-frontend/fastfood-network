package org.fastfood.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.fastfood.inventory.domain.InventoryPolicy;
import org.fastfood.inventory.domain.InventoryProduct;
import org.fastfood.inventory.domain.StockRejected;
import org.springframework.stereotype.Component;

@Component
class InventoryBalances {
    private final InventoryRepository inventory;

    InventoryBalances(InventoryRepository inventory) {
        this.inventory = inventory;
    }

    InventoryProduct lockProduct(String code) {
        return inventory.lockProduct(code).orElseThrow(() -> new StockRejected("Продукт не найден."));
    }

    void refresh(InventoryProduct product, LocalDate date, boolean changed) {
        BigDecimal available = InventoryPolicy.available(inventory.batches(product.code()), date);
        boolean critical = available.compareTo(product.reorderPoint()) < 0;
        if (changed || critical != product.critical()) {
            inventory.updateProduct(product.code(), critical, changed);
        }
        if (critical && !product.critical()) {
            inventory.recordCriticalLevel(product.code(), available);
        }
    }
}
