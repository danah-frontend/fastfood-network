package org.fastfood.inventory.application;

import java.util.List;

import org.fastfood.inventory.domain.InventoryProduct;
import org.fastfood.inventory.domain.StockRejected;
import org.fastfood.shared.RestaurantCalendar;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class InventoryCatalog {
    private final InventoryRepository inventory;
    private final RestaurantCalendar calendar;

    public InventoryCatalog(InventoryRepository inventory, RestaurantCalendar calendar) {
        this.inventory = inventory;
        this.calendar = calendar;
    }

    public List<ProductBalance> balances() {
        return inventory.balances(calendar.today());
    }

    public InventoryProduct product(String code) {
        return inventory.product(code).orElseThrow(() -> new StockRejected("Продукт не найден."));
    }
}
