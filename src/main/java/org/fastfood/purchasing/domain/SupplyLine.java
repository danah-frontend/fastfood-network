package org.fastfood.purchasing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.fastfood.shared.Quantity;

public record SupplyLine(UUID id, String productCode, BigDecimal quantity, LocalDate expiresOn) {
    public static SupplyLine ordered(String productCode, BigDecimal quantity) {
        return new SupplyLine(UUID.randomUUID(), productCode, Quantity.positive(quantity), null);
    }

    SupplyLine inspected(LocalDate expiry) {
        return new SupplyLine(id, productCode, quantity, expiry);
    }
}
