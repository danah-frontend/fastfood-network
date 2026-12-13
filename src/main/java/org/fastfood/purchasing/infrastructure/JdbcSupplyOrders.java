package org.fastfood.purchasing.infrastructure;

import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.fastfood.purchasing.application.SupplyOrders;
import org.fastfood.purchasing.domain.SupplyLine;
import org.fastfood.purchasing.domain.SupplyOrder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSupplyOrders implements SupplyOrders {
    private final JdbcClient jdbc;

    JdbcSupplyOrders(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(SupplyOrder order) {
        jdbc.sql("INSERT INTO supply_orders (id, supplier, status) VALUES (:id, :supplier, :status)")
                .param("id", order.id()).param("supplier", order.supplier()).param("status", order.status().name())
                .update();
        insertLines(order);
    }

    @Override
    public Optional<SupplyOrder> find(UUID id) {
        return load(id, "SELECT supplier, status, inspection_passed FROM supply_orders WHERE id = :id");
    }

    @Override
    public Optional<SupplyOrder> lock(UUID id) {
        return load(id, "SELECT supplier, status, inspection_passed FROM supply_orders WHERE id = :id FOR UPDATE");
    }

    private Optional<SupplyOrder> load(UUID id, String sql) {
        return jdbc.sql(sql).param("id", id).query((row, index) -> new SupplyOrder(id, row.getString("supplier"),
                SupplyOrder.Status.valueOf(row.getString("status")), row.getObject("inspection_passed", Boolean.class),
                List.of())).optional()
                .map(header -> new SupplyOrder(id, header.supplier(), header.status(), header.inspectionPassed(),
                        lines(id)));
    }

    private List<SupplyLine> lines(UUID id) {
        return jdbc.sql("""
                SELECT id, product_code, quantity, expires_on FROM supply_order_lines
                WHERE supply_id = :id ORDER BY line_number
                """).param("id", id).query((row, index) -> new SupplyLine(row.getObject("id", UUID.class),
                row.getString("product_code"), row.getBigDecimal("quantity"), row.getObject("expires_on", LocalDate.class)))
                .list();
    }

    @Override
    public List<Summary> summaries() {
        return jdbc.sql("SELECT id, supplier, status, created_at FROM supply_orders ORDER BY created_at DESC, id")
                .query((row, index) -> new Summary(row.getObject("id", UUID.class), row.getString("supplier"),
                        SupplyOrder.Status.valueOf(row.getString("status")), row.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    @Override
    public void update(SupplyOrder before, SupplyOrder after) {
        jdbc.sql("UPDATE supply_orders SET status = :status, inspection_passed = :passed WHERE id = :id")
                .param("id", after.id()).param("status", after.status().name())
                .param("passed", after.inspectionPassed(), Types.BOOLEAN).update();
        if (!before.lines().equals(after.lines())) {
            jdbc.sql("DELETE FROM supply_order_lines WHERE supply_id = :id").param("id", after.id()).update();
            insertLines(after);
        }
    }

    private void insertLines(SupplyOrder order) {
        int lineNumber = 1;
        for (SupplyLine line : order.lines()) {
            jdbc.sql("""
                    INSERT INTO supply_order_lines (id, supply_id, line_number, product_code, quantity, expires_on)
                    VALUES (:id, :supplyId, :lineNumber, :code, :quantity, :expiry)
                    """).param("id", line.id()).param("supplyId", order.id()).param("lineNumber", lineNumber++)
                    .param("code", line.productCode()).param("quantity", line.quantity())
                    .param("expiry", line.expiresOn(), Types.DATE).update();
        }
    }
}
