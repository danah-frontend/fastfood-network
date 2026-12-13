package org.fastfood.orders.infrastructure;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.orders.application.CustomerOrderRepository;
import org.fastfood.orders.application.OrderSummary;
import org.fastfood.orders.domain.CustomerOrder;
import org.fastfood.orders.domain.CustomerOrderCompleted;
import org.fastfood.orders.domain.OrderItem;
import org.fastfood.orders.domain.OrderLine;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCustomerOrderRepository implements CustomerOrderRepository {
    private final JdbcClient jdbc;

    JdbcCustomerOrderRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(CustomerOrder order) {
        jdbc.sql("INSERT INTO customer_orders (id, status) VALUES (:id, :status)")
                .param("id", order.id())
                .param("status", order.status().name())
                .update();
        insertLines(order);
    }

    private void insertLines(CustomerOrder order) {
        int lineNumber = 1;
        for (OrderLine line : order.lines()) {
            OrderItem item = line.item();
            jdbc.sql("""
                    INSERT INTO customer_order_items (order_id, line_number, line_id, name, quantity, unit_price, ready)
                    VALUES (:orderId, :lineNumber, :lineId, :name, :quantity, :unitPrice, :ready)
                    """)
                    .param("orderId", order.id())
                    .param("lineNumber", lineNumber++)
                    .param("lineId", line.id())
                    .param("name", item.name())
                    .param("quantity", item.quantity())
                    .param("unitPrice", item.unitPrice())
                    .param("ready", line.ready())
                    .update();
        }
    }

    @Override
    public Optional<CustomerOrder> findByIdForUpdate(UUID id) {
        return load(id, "SELECT status FROM customer_orders WHERE id = :id FOR UPDATE");
    }

    @Override
    public Optional<CustomerOrder> findById(UUID id) {
        return load(id, "SELECT status FROM customer_orders WHERE id = :id");
    }

    private Optional<CustomerOrder> load(UUID id, String sql) {
        return jdbc.sql(sql)
                .param("id", id)
                .query(String.class)
                .optional()
                .map(status -> new CustomerOrder(id, CustomerOrder.Status.valueOf(status), findLines(id)));
    }

    private List<OrderLine> findLines(UUID id) {
        return jdbc.sql("""
                SELECT line_id, name, quantity, unit_price, ready FROM customer_order_items
                WHERE order_id = :id ORDER BY line_number
                """)
                .param("id", id)
                .query((row, rowNumber) -> new OrderLine(
                        row.getObject("line_id", UUID.class),
                        new OrderItem(row.getString("name"), row.getInt("quantity"), row.getBigDecimal("unit_price")),
                        row.getBoolean("ready")))
                .list();
    }

    @Override
    public List<OrderSummary> findSummaries() {
        return jdbc.sql("""
                SELECT orders.id, orders.status, orders.created_at, completion.completed_at,
                       coalesce(completion.total_amount, sum(items.quantity * items.unit_price), 0) AS total_amount
                FROM customer_orders orders
                LEFT JOIN customer_order_items items ON items.order_id = orders.id
                LEFT JOIN customer_order_completions completion ON completion.order_id = orders.id
                GROUP BY orders.id, completion.completed_at, completion.total_amount
                ORDER BY orders.created_at DESC, orders.id
                """)
                .query((row, rowNumber) -> new OrderSummary(
                        row.getObject("id", UUID.class),
                        CustomerOrder.Status.valueOf(row.getString("status")),
                        row.getObject("created_at", OffsetDateTime.class),
                        row.getObject("completed_at", OffsetDateTime.class),
                        row.getBigDecimal("total_amount")))
                .list();
    }

    @Override
    public void update(CustomerOrder before, CustomerOrder after) {
        if (!before.lines().equals(after.lines())) {
            jdbc.sql("DELETE FROM customer_order_items WHERE order_id = :id")
                    .param("id", after.id()).update();
            insertLines(after);
        }
        if (before.status() != after.status()) {
            jdbc.sql("UPDATE customer_orders SET status = :status WHERE id = :id")
                    .param("status", after.status().name())
                    .param("id", after.id()).update();
        }
    }

    @Override
    public void recordCompletion(CustomerOrderCompleted completion) {
        jdbc.sql("""
                INSERT INTO customer_order_completions (order_id, completed_at, total_amount)
                VALUES (:id, :completedAt, :totalAmount)
                """)
                .param("id", completion.orderId())
                .param("completedAt", completion.completedAt().atOffset(ZoneOffset.UTC))
                .param("totalAmount", completion.totalAmount())
                .update();
    }
}
