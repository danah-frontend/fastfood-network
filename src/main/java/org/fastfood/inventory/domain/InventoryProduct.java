package org.fastfood.inventory.domain;

import java.math.BigDecimal;

public record InventoryProduct(String code, String name, BigDecimal reorderPoint, long revision, boolean critical) {}
