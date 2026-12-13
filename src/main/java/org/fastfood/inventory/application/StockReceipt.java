package org.fastfood.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import org.fastfood.shared.Quantity;

public record StockReceipt(UUID sourceLineId, String productCode, BigDecimal quantity, LocalDate expiresOn) {
    public StockReceipt {
        Objects.requireNonNull(sourceLineId);
        Objects.requireNonNull(productCode);
        Objects.requireNonNull(expiresOn);
        quantity = Quantity.positive(quantity);
    }
}
