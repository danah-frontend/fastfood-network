package org.fastfood.inventory.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record StockBatch(UUID id, String productCode, LocalDate expiresOn, BigDecimal quantity) {
    public boolean usableOn(LocalDate date) {
        return !expiresOn.isBefore(date);
    }
}
