package org.fastfood.purchasing.infrastructure;

import org.fastfood.purchasing.application.SupplierGateway;
import org.fastfood.purchasing.domain.SupplyOrder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class SimulatedSupplierGateway implements SupplierGateway {
    private final JdbcClient jdbc;

    SimulatedSupplierGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void send(SupplyOrder order) {
        jdbc.sql("INSERT INTO simulated_supplier_requests (order_id) VALUES (:id) ON CONFLICT (order_id) DO NOTHING")
                .param("id", order.id()).update();
    }
}
