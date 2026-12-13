package org.fastfood.analytics.infrastructure;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import org.fastfood.analytics.application.AnalyticsUnavailable;
import org.fastfood.analytics.application.CompletedOrderProjection;
import org.fastfood.analytics.application.CompletedOrdersQuery;
import org.fastfood.analytics.application.CompletedOrdersStats;
import org.fastfood.orders.domain.CustomerOrderCompleted;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
class ClickHouseCompletedOrders implements CompletedOrderProjection, CompletedOrdersQuery {
    private static final DateTimeFormatter CLICKHOUSE_UTC =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSS").withZone(ZoneOffset.UTC);

    private final String url;
    private final Properties connectionProperties = new Properties();

    ClickHouseCompletedOrders(@Value("${fastfood.analytics.clickhouse.url}") String url,
                             @Value("${fastfood.analytics.clickhouse.user}") String user,
                             @Value("${fastfood.analytics.clickhouse.password}") String password) {
        this.url = url;
        connectionProperties.setProperty("user", user);
        connectionProperties.setProperty("password", password);
        connectionProperties.setProperty("connection_timeout", "2000");
        connectionProperties.setProperty("socket_timeout", "3000");
        connectionProperties.setProperty("retry", "0");
        connectionProperties.setProperty("clickhouse_setting_async_insert", "0");
    }

    @Override
    public void append(List<CustomerOrderCompleted> completions) {
        try (Connection connection = DriverManager.getConnection(url, connectionProperties)) {
            ensureTable(connection);
            try (var insert = connection.prepareStatement("""
                    INSERT INTO completed_orders (order_id, completed_at, total_amount) VALUES (?, ?, ?)
                    """)) {
                for (CustomerOrderCompleted order : completions) {
                    insert.setObject(1, order.orderId());
                    insert.setString(2, CLICKHOUSE_UTC.format(order.completedAt()));
                    insert.setBigDecimal(3, order.totalAmount());
                    insert.addBatch();
                }
                int[] results = insert.executeBatch();
                if (results.length != completions.size()
                        || Arrays.stream(results).anyMatch(result -> result == Statement.EXECUTE_FAILED)) {
                    throw new SQLException("ClickHouse did not acknowledge the entire batch");
                }
            }
        } catch (SQLException failure) {
            throw new AnalyticsUnavailable(failure);
        }
    }

    @Override
    public CompletedOrdersStats summarize(Instant startInclusive, Instant endExclusive) {
        try (Connection connection = DriverManager.getConnection(url, connectionProperties)) {
            ensureTable(connection);
            // Retries can leave duplicates visible until ClickHouse merges the relevant parts.
            try (var report = connection.prepareStatement("""
                    SELECT count() AS order_count, sum(total_amount) AS total_amount
                    FROM (
                        SELECT order_id, max(total_amount) AS total_amount
                        FROM completed_orders
                        WHERE toUnixTimestamp64Micro(completed_at) >= ?
                          AND toUnixTimestamp64Micro(completed_at) < ?
                        GROUP BY order_id
                    )
                    """)) {
                report.setLong(1, ChronoUnit.MICROS.between(Instant.EPOCH, startInclusive));
                report.setLong(2, ChronoUnit.MICROS.between(Instant.EPOCH, endExclusive));
                try (var result = report.executeQuery()) {
                    if (!result.next()) {
                        throw new SQLException("ClickHouse did not return the report");
                    }
                    return new CompletedOrdersStats(result.getLong("order_count"), result.getBigDecimal("total_amount"));
                }
            }
        } catch (SQLException failure) {
            throw new AnalyticsUnavailable(failure);
        }
    }

    private void ensureTable(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS completed_orders (
                        order_id UUID,
                        completed_at DateTime64(6, 'UTC'),
                        total_amount Decimal(38, 2)
                    )
                    ENGINE = ReplacingMergeTree
                    ORDER BY (completed_at, order_id)
                    """);
        }
    }
}
