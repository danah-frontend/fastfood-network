package org.fastfood.outbox.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.fastfood.orders.domain.CustomerOrderCompleted;
import org.fastfood.outbox.application.PendingOrderCompletions;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPendingOrderCompletions implements PendingOrderCompletions {
    private final JdbcClient jdbc;

    JdbcPendingOrderCompletions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<CustomerOrderCompleted> claim(int limit) {
        return jdbc.sql("""
                SELECT order_id, completed_at, total_amount
                FROM customer_order_completions
                WHERE exported_at IS NULL
                ORDER BY completed_at, order_id
                LIMIT :limit
                FOR UPDATE SKIP LOCKED
                """)
                .param("limit", limit)
                .query((row, index) -> new CustomerOrderCompleted(
                        row.getObject("order_id", UUID.class),
                        row.getObject("completed_at", OffsetDateTime.class).toInstant(),
                        row.getBigDecimal("total_amount")))
                .list();
    }

    @Override
    public void markExported(List<UUID> orderIds) {
        jdbc.sql("UPDATE customer_order_completions SET exported_at = now() WHERE order_id IN (:ids)")
                .param("ids", orderIds)
                .update();
    }
}
