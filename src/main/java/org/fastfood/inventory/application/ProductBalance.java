package org.fastfood.inventory.application;

import java.math.BigDecimal;

import org.fastfood.inventory.domain.InventoryProduct;

public record ProductBalance(InventoryProduct product, BigDecimal available) {
    public boolean belowThreshold() {
        return available.compareTo(product.reorderPoint()) < 0;
    }
}
