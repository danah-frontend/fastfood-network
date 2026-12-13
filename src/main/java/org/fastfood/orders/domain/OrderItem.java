package org.fastfood.orders.domain;

import java.math.BigDecimal;

public record OrderItem(String name, int quantity, BigDecimal unitPrice) {
    private static final BigDecimal PRICE_LIMIT = new BigDecimal("10000000000");

    public OrderItem {
        if (name == null || name.isBlank() || name.codePointCount(0, name.length()) > 200) {
            throw new IllegalArgumentException("Название позиции должно содержать от 1 до 200 символов");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше нуля");
        }
        if (unitPrice == null || unitPrice.signum() < 0 || unitPrice.compareTo(PRICE_LIMIT) >= 0
                || unitPrice.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Цена должна быть неотрицательной и содержать не более двух знаков после запятой");
        }
        unitPrice = unitPrice.setScale(2);
    }
}
