package org.fastfood.outbox.application;

import java.util.List;
import java.util.UUID;

import org.fastfood.orders.domain.CustomerOrderCompleted;

public interface PendingOrderCompletions {
    List<CustomerOrderCompleted> claim(int limit);

    void markExported(List<UUID> orderIds);
}
