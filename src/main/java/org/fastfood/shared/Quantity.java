package org.fastfood.shared;

import java.math.BigDecimal;

public final class Quantity {
    private static final BigDecimal LIMIT = new BigDecimal("100000000000");

    private Quantity() {}

    public static BigDecimal nonNegative(BigDecimal amount) {
        if (amount == null || amount.signum() < 0 || amount.compareTo(LIMIT) >= 0
                || amount.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException("Введите неотрицательное количество с точностью до 0,001 кг.");
        }
        return amount.setScale(3);
    }

    public static BigDecimal positive(BigDecimal amount) {
        BigDecimal normalized = nonNegative(amount);
        if (normalized.signum() == 0) {
            throw new IllegalArgumentException("Количество должно быть больше нуля.");
        }
        return normalized;
    }
}
