package org.fastfood.inventory.infrastructure;

import org.fastfood.inventory.application.InventoryWorkflow;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "fastfood.inventory.expiry.enabled", havingValue = "true", matchIfMissing = true)
class ExpiredStockJob {
    private final InventoryWorkflow inventory;

    ExpiredStockJob(InventoryWorkflow inventory) {
        this.inventory = inventory;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "${fastfood.restaurant.zone}")
    void writeOff() {
        inventory.writeOffExpired();
    }
}
