package org.fastfood.inventory.domain;

public class StockRejected extends IllegalStateException {
    public StockRejected(String message) {
        super(message);
    }
}
