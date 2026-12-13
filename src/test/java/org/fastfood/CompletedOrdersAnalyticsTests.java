package org.fastfood;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.fastfood.analytics.application.CompletedOrdersReport;
import org.fastfood.analytics.application.CompletedOrdersStats;
import org.fastfood.analytics.application.AnalyticsUnavailable;
import org.fastfood.orders.application.CreateDraftOrder;
import org.fastfood.orders.application.OrderWorkflow;
import org.fastfood.orders.application.PlaceOrder;
import org.fastfood.orders.domain.OrderItem;
import org.fastfood.outbox.application.ExportOrderCompletions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"fastfood.analytics.sync.enabled=false", "fastfood.inventory.expiry.enabled=false"})
@AutoConfigureMockMvc
class CompletedOrdersAnalyticsTests {
    @Container
    static final GenericContainer<?> CLICKHOUSE =
            new GenericContainer<>(DockerImageName.parse("clickhouse/clickhouse-server:25.8"))
                    .withEnv("CLICKHOUSE_DB", "analytics")
                    .withEnv("CLICKHOUSE_USER", "analytics")
                    .withEnv("CLICKHOUSE_PASSWORD", "analytics_dev")
                    .withExposedPorts(8123)
                    .waitingFor(Wait.forHttp("/ping").forPort(8123));

    @DynamicPropertySource
    static void clickHouseUrl(DynamicPropertyRegistry properties) {
        properties.add("fastfood.analytics.clickhouse.url",
                () -> "jdbc:clickhouse:http://" + CLICKHOUSE.getHost() + ":" + CLICKHOUSE.getMappedPort(8123)
                        + "/analytics");
    }

    @Autowired private CreateDraftOrder drafts;
    @Autowired private PlaceOrder placement;
    @Autowired private OrderWorkflow workflow;
    @Autowired private ExportOrderCompletions exporter;
    @Autowired private CompletedOrdersReport report;
    @Autowired private JdbcClient jdbc;
    @Autowired private MockMvc mvc;

    @Test
    void showsCompletedOrdersInBrowserAndRecoversAfterAnUnacknowledgedWrite() throws Exception {
        LocalDate today = report.today();
        var previous = report.summarize(today, today);
        var item = new OrderItem("Burger", 2, new BigDecimal("245.50"));
        var order = drafts.create(List.of(item));
        workflow.cancel(drafts.create(List.of(item)).id());
        placement.place(order.id());
        workflow.startCooking(order.id());
        workflow.markReady(order.id(), order.lines().getFirst().id());
        workflow.complete(order.id());

        assertThat(pending(order.id())).isTrue();
        jdbc.sql("""
                ALTER TABLE customer_order_completions ADD CONSTRAINT test_reject_export_marker
                CHECK (exported_at IS NULL) NOT VALID
                """).update();
        try {
            assertThatThrownBy(exporter::exportNextBatch).isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbc.sql("ALTER TABLE customer_order_completions DROP CONSTRAINT test_reject_export_marker").update();
        }

        assertThat(pending(order.id())).isTrue();
        assertThat(exporter.exportNextBatch()).isOne();
        assertThat(pending(order.id())).isFalse();
        assertThat(exporter.exportNextBatch()).isZero();

        var page = mvc.perform(get("/analytics").param("from", today.toString()).param("to", today.toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Сумма выданных заказов")))
                .andReturn();
        var stats = (CompletedOrdersStats) page.getModelAndView().getModel().get("stats");
        assertThat(stats.orderCount()).isEqualTo(previous.orderCount() + 1);
        assertThat(stats.totalAmount()).isEqualByComparingTo(previous.totalAmount().add(new BigDecimal("491.00")));
    }

    @Test
    void completesOrderWhileClickHouseIsUnavailableAndExportsAfterRecovery() throws Exception {
        var order = drafts.create(List.of(new OrderItem("Fries", 1, new BigDecimal("99.90"))));
        placement.place(order.id());
        workflow.startCooking(order.id());
        workflow.markReady(order.id(), order.lines().getFirst().id());

        var docker = CLICKHOUSE.getDockerClient();
        docker.pauseContainerCmd(CLICKHOUSE.getContainerId()).exec();
        try {
            assertThat(workflow.complete(order.id())).isPresent();
            assertThatThrownBy(exporter::exportNextBatch).isInstanceOf(AnalyticsUnavailable.class);
            assertThat(pending(order.id())).isTrue();
            mvc.perform(get("/analytics")).andExpect(status().isServiceUnavailable())
                    .andExpect(content().string(containsString("Отчёт временно недоступен")));
        } finally {
            docker.unpauseContainerCmd(CLICKHOUSE.getContainerId()).exec();
        }

        assertThat(exporter.exportNextBatch()).isOne();
        assertThat(pending(order.id())).isFalse();
    }

    @Test
    void includesBothDatesInRestaurantTimeAndExcludesTheNextDay() {
        insertCompletion("2025-03-14T20:59:59.999999Z", "90.00");
        insertCompletion("2025-03-14T21:00:00Z", "10.10");
        insertCompletion("2025-03-16T20:59:59.999999Z", "20.25");
        insertCompletion("2025-03-16T21:00:00Z", "90.00");
        assertThat(exporter.exportNextBatch()).isEqualTo(4);

        var stats = report.summarize(LocalDate.parse("2025-03-15"), LocalDate.parse("2025-03-16"));
        assertThat(stats.orderCount()).isEqualTo(2);
        assertThat(stats.totalAmount()).isEqualByComparingTo("30.35");
        var empty = report.summarize(LocalDate.parse("2025-03-20"), LocalDate.parse("2025-03-20"));
        assertThat(empty.orderCount()).isZero();
        assertThat(empty.totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void rejectsReversedDateRangeInBrowser() throws Exception {
        mvc.perform(get("/analytics").param("from", "2025-03-16").param("to", "2025-03-15"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("Начало периода должно быть не позже окончания")));
    }

    private boolean pending(UUID orderId) {
        return jdbc.sql("SELECT exported_at IS NULL FROM customer_order_completions WHERE order_id = :id")
                .param("id", orderId).query(Boolean.class).single();
    }

    private void insertCompletion(String date, String amount) {
        UUID orderId = UUID.randomUUID();
        jdbc.sql("INSERT INTO customer_orders (id, status) VALUES (:id, 'COMPLETED')")
                .param("id", orderId).update();
        jdbc.sql("""
                INSERT INTO customer_order_completions (order_id, completed_at, total_amount)
                VALUES (:id, :completedAt, :amount)
                """)
                .param("id", orderId)
                .param("completedAt", OffsetDateTime.parse(date))
                .param("amount", new BigDecimal(amount))
                .update();
    }
}
