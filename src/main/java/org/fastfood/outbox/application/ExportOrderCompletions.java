package org.fastfood.outbox.application;

import org.fastfood.analytics.application.CompletedOrderProjection;
import org.fastfood.orders.domain.CustomerOrderCompleted;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExportOrderCompletions {
    private static final int BATCH_SIZE = 100;

    private final PendingOrderCompletions pending;
    private final CompletedOrderProjection projection;

    public ExportOrderCompletions(PendingOrderCompletions pending, CompletedOrderProjection projection) {
        this.pending = pending;
        this.projection = projection;
    }

    @Transactional
    public int exportNextBatch() {
        var completions = pending.claim(BATCH_SIZE);
        if (completions.isEmpty()) {
            return 0;
        }
        projection.append(completions);
        pending.markExported(completions.stream().map(CustomerOrderCompleted::orderId).toList());
        return completions.size();
    }
}
