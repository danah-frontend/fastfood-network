package org.fastfood;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.fastfood.inventory.application.InventoryWorkflow;
import org.fastfood.inventory.application.ReceiveStock;
import org.fastfood.inventory.application.StockReceipt;
import org.fastfood.inventory.domain.StockRejected;
import org.fastfood.purchasing.application.AcceptProducts;
import org.fastfood.purchasing.application.PurchasingWorkflow;
import org.fastfood.purchasing.domain.SupplyLine;
import org.fastfood.purchasing.domain.SupplyOrder;
import org.fastfood.purchasing.domain.SupplyOrder.Status;
import org.fastfood.shared.RestaurantCalendar;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"fastfood.analytics.sync.enabled=false", "fastfood.inventory.expiry.enabled=false"})
@AutoConfigureMockMvc
class PurchasingInventoryTests {
    @Autowired private PurchasingWorkflow purchasing;
    @Autowired private AcceptProducts acceptance;
    @Autowired private InventoryWorkflow inventory;
    @Autowired private ReceiveStock receiveStock;
    @Autowired private RestaurantCalendar calendar;
    @Autowired private JdbcClient jdbc;
    @Autowired private MockMvc mvc;

    @Test
    void acceptsWholeDeliveryThroughBrowserAndReceivesEachLineOnlyOnce() throws Exception {
        product("accept-a", "Приёмка А", "2");
        product("accept-b", "Приёмка Б", "2");
        var response = mvc.perform(post("/purchasing/drafts").param("supplier", "Демо-поставщик")
                        .param("product", "accept-a").param("quantity", "3.500"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse();
        String supplyUrl = response.getRedirectedUrl();
        UUID id = UUID.fromString(supplyUrl.substring("/purchasing/".length()));

        mvc.perform(post(supplyUrl + "/lines").param("product", "accept-b").param("quantity", "2"))
                .andExpect(status().is3xxRedirection());
        for (String action : List.of("send", "confirm", "dispatch", "arrive")) {
            mvc.perform(post(supplyUrl + "/" + action)).andExpect(status().is3xxRedirection());
        }
        assertThat(purchasing.find(id).orElseThrow().status()).isEqualTo(Status.ARRIVED);
        assertThat(jdbc.sql("SELECT count(*) FROM simulated_supplier_requests WHERE order_id = :id")
                .param("id", id).query(Long.class).single()).isOne();
        mvc.perform(get(supplyUrl)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Проверка качества")));
        mvc.perform(post(supplyUrl + "/accept")).andExpect(flash().attributeExists("supplyError"));
        assertThat(inventory.detail("accept-a").batches()).isEmpty();

        List<SupplyLine> lines = purchasing.find(id).orElseThrow().lines();
        LocalDate today = calendar.today();
        mvc.perform(post(supplyUrl + "/inspect").param("passed", "true")
                        .param("lineId", lines.get(0).id().toString(), lines.get(1).id().toString())
                        .param("expiry", today.toString(), today.plusDays(2).toString()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post(supplyUrl + "/accept")).andExpect(status().is3xxRedirection());
        mvc.perform(post(supplyUrl + "/accept")).andExpect(status().is3xxRedirection());
        assertThat(purchasing.find(id).orElseThrow().status()).isEqualTo(Status.ACCEPTED);

        receiveStock.receive(List.of(new StockReceipt(lines.getFirst().id(), "accept-a", amount("3.500"), today)));
        assertThat(inventory.detail("accept-a").balance().available()).isEqualByComparingTo("3.500");
        assertThat(inventory.detail("accept-b").balance().available()).isEqualByComparingTo("2.000");
        assertThat(inventory.detail("accept-a").batches()).hasSize(1);
        assertThat(inventory.detail("accept-a").movements()).hasSize(1);
        assertThat(inventory.detail("accept-b").movements()).hasSize(1);
        mvc.perform(get(supplyUrl)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Принята и оприходована")));
        mvc.perform(get("/inventory/accept-a")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Поступление")));
    }

    @Test
    void refusesInvalidTransitionsAndReturnsRejectedDeliveryWithoutReceipts() throws Exception {
        product("return-test", "Возвратный продукт", "1");
        UUID empty = purchasing.createDraft("Демо-поставщик", null, null).id();
        assertThatThrownBy(() -> purchasing.send(empty)).isInstanceOf(SupplyOrder.Rejected.class);

        UUID declined = purchasing.createDraft("Демо-поставщик", "return-test", amount("2")).id();
        purchasing.send(declined);
        purchasing.rejectBySupplier(declined);
        assertThatThrownBy(() -> purchasing.dispatch(declined)).isInstanceOf(SupplyOrder.Rejected.class);
        assertThat(purchasing.find(declined).orElseThrow().status()).isEqualTo(Status.SUPPLIER_REJECTED);

        UUID rejected = purchasing.createDraft("Демо-поставщик", "return-test", amount("3")).id();
        arrive(rejected);
        mvc.perform(post("/purchasing/{id}/inspect", rejected).param("passed", "false"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/purchasing/{id}/accept", rejected)).andExpect(flash().attributeExists("supplyError"));
        mvc.perform(post("/purchasing/{id}/return", rejected)).andExpect(status().is3xxRedirection());
        mvc.perform(post("/purchasing/{id}/confirm-return", rejected)).andExpect(status().is3xxRedirection());

        assertThat(purchasing.find(rejected).orElseThrow().status()).isEqualTo(Status.RETURNED);
        assertThat(inventory.detail("return-test").batches()).isEmpty();
    }

    @Test
    void rollsBackTheEntireReceiptWhenALaterLineHasExpired() {
        product("rollback-a", "Проверка А", "1");
        product("rollback-z", "Проверка Б", "1");
        UUID id = purchasing.createDraft("Демо-поставщик", "rollback-a", amount("2")).id();
        purchasing.addLine(id, "rollback-z", amount("2"));
        arrive(id);
        var lines = purchasing.find(id).orElseThrow().lines();
        LocalDate today = calendar.today();
        purchasing.inspect(id, true, Map.of(lines.get(0).id(), today, lines.get(1).id(), today));

        jdbc.sql("UPDATE supply_order_lines SET expires_on = :yesterday WHERE id = :id")
                .param("yesterday", today.minusDays(1)).param("id", lines.getLast().id()).update();

        assertThatThrownBy(() -> acceptance.accept(id)).isInstanceOf(StockRejected.class);
        assertThat(purchasing.find(id).orElseThrow().status()).isEqualTo(Status.CHECKED);
        var firstProduct = inventory.detail("rollback-a");
        assertThat(firstProduct.batches()).isEmpty();
        assertThat(firstProduct.movements()).isEmpty();
        assertThat(firstProduct.balance().product().revision()).isZero();
        assertThat(inventory.detail("rollback-z").batches()).isEmpty();
    }

    @Test
    void consumesFefoWithoutUsingExpiredStockAndShowsDeficitToManager() throws Exception {
        product("fefo-test", "Продукт FEFO", "3");
        LocalDate today = calendar.today();
        UUID expiresToday = receive("fefo-test", "3", today);
        UUID later = receive("fefo-test", "4", today.plusDays(3));
        UUID expired = receive("fefo-test", "10", today.plusDays(1));
        jdbc.sql("UPDATE inventory_batches SET expires_on = :yesterday WHERE id = :id")
                .param("yesterday", today.minusDays(1)).param("id", expired).update();
        assertThat(inventory.detail("fefo-test").balance().available()).isEqualByComparingTo("7");
        String expiredLabel = expired.toString().substring(0, 8);
        mvc.perform(get("/inventory")).andExpect(status().isOk())
                .andExpect(content().string(containsString(expiredLabel)))
                .andExpect(content().string(not(containsString(expiresToday.toString().substring(0, 8)))));

        mvc.perform(post("/inventory/fefo-test/consume").param("quantity", "5"))
                .andExpect(status().is3xxRedirection());
        assertThat(batchQuantity(expiresToday)).isEqualByComparingTo("0");
        assertThat(batchQuantity(later)).isEqualByComparingTo("2");
        assertThat(batchQuantity(expired)).isEqualByComparingTo("10");
        mvc.perform(post("/inventory/fefo-test/consume").param("quantity", "2.001"))
                .andExpect(flash().attributeExists("inventoryError"));
        assertThat(batchQuantity(later)).isEqualByComparingTo("2");
        mvc.perform(post("/inventory/write-off")).andExpect(status().is3xxRedirection());
        assertThat(batchQuantity(expired)).isEqualByComparingTo("0");
        assertThat(inventory.writeOffExpired()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM inventory_critical_stock_events WHERE product_code = 'fefo-test'")
                .query(Long.class).single()).isOne();
        mvc.perform(get("/inventory")).andExpect(status().isOk())
                .andExpect(content().string(containsString("/purchasing?product=fefo-test")))
                .andExpect(content().string(not(containsString(expiredLabel))));
        mvc.perform(get("/purchasing").param("product", "fefo-test")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Ниже складского порога: Продукт FEFO")));
    }

    @Test
    void rejectsInvalidConsumptionWithoutChangingAnyBatchOrMovement() throws Exception {
        String code = "fefo-atomic";
        product(code, "Две партии", "1");
        LocalDate today = calendar.today();
        receive(code, "3", today.plusDays(1));
        receive(code, "4", today.plusDays(2));
        var before = inventory.detail(code);
        for (String invalid : List.of("0", "-1", "7.001")) {
            mvc.perform(post("/inventory/{code}/consume", code).param("quantity", invalid))
                    .andExpect(flash().attributeExists("inventoryError"));
            assertThat(inventory.detail(code)).isEqualTo(before);
        }
    }

    @Test
    void rejectsAdjustmentWhenBatchExpiresAfterCounting() {
        String code = "expired-count";
        product(code, "Смена даты", "1");
        LocalDate today = calendar.today();
        UUID batch = receive(code, "3", today);
        var before = inventory.detail(code);
        UUID count = inventory.takeStock(code, before.balance().product().revision(), Map.of(batch, amount("4")));
        jdbc.sql("UPDATE inventory_batches SET expires_on = :yesterday WHERE id = :id")
                .param("yesterday", today.minusDays(1)).param("id", batch).update();

        assertThatThrownBy(() -> inventory.adjustStock(code, count)).isInstanceOf(StockRejected.class);
        assertThat(batchQuantity(batch)).isEqualByComparingTo("3");
        assertThat(inventory.detail(code).movements()).isEqualTo(before.movements());
    }

    @Test
    void showsFefoFormAndRejectsConsumptionWhenStockIsEmpty() throws Exception {
        product("empty-fefo-test", "Продукт без запаса", "1");
        mvc.perform(get("/inventory/empty-fefo-test"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/inventory/empty-fefo-test/consume")))
                .andExpect(content().string(containsString("Списать по FEFO")));

        mvc.perform(post("/inventory/empty-fefo-test/consume").param("quantity", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("inventoryError", "Недостаточно пригодного запаса для расхода."));

        var stock = inventory.detail("empty-fefo-test");
        assertThat(stock.balance().available()).isZero();
        assertThat(stock.movements()).isEmpty();
    }

    @Test
    void rejectsStaleStocktakeAndAppliesFreshCorrectionOnce() throws Exception {
        product("count-test", "Продукт для подсчёта", "1");
        UUID batch = receive("count-test", "4", calendar.today().plusDays(1));
        long revision = inventory.detail("count-test").balance().product().revision();
        UUID stale = inventory.takeStock("count-test", revision, Map.of(batch, amount("3.5")));
        inventory.consume("count-test", amount("1"));

        assertThatThrownBy(() -> inventory.adjustStock("count-test", stale)).isInstanceOf(StockRejected.class);
        assertThatThrownBy(() -> inventory.takeStock("count-test", revision, Map.of(batch, amount("2.25"))))
                .isInstanceOf(StockRejected.class);
        assertThat(batchQuantity(batch)).isEqualByComparingTo("3");

        long currentRevision = inventory.detail("count-test").balance().product().revision();
        mvc.perform(post("/inventory/count-test/stocktakes").param("revision", Long.toString(currentRevision))
                        .param("batchId", batch.toString()).param("counted", "2.25"))
                .andExpect(status().is3xxRedirection());
        UUID fresh = inventory.detail("count-test").stocktakes().getFirst().id();
        assertThat(fresh).isNotEqualTo(stale);
        mvc.perform(get("/inventory/count-test")).andExpect(status().isOk())
                .andExpect(content().string(containsString("подсчитано 2.250 кг")));
        mvc.perform(post("/inventory/count-test/stocktakes/{id}/adjust", fresh))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/inventory/count-test/stocktakes/{id}/adjust", fresh))
                .andExpect(flash().attributeExists("inventoryError"));
        assertThat(batchQuantity(batch)).isEqualByComparingTo("2.250");
        assertThat(jdbc.sql("SELECT count(*) FROM inventory_movements WHERE batch_id = :id AND kind = 'ADJUSTED'")
                .param("id", batch).query(Long.class).single()).isOne();
    }

    private void arrive(UUID id) {
        purchasing.send(id);
        purchasing.confirmBySupplier(id);
        purchasing.dispatch(id);
        purchasing.arrive(id);
    }

    private void product(String code, String name, String threshold) {
        jdbc.sql("INSERT INTO inventory_products (code, name, reorder_point) VALUES (:code, :name, :threshold)")
                .param("code", code).param("name", name).param("threshold", amount(threshold)).update();
    }

    private UUID receive(String code, String quantity, LocalDate expiry) {
        UUID source = UUID.randomUUID();
        receiveStock.receive(List.of(new StockReceipt(source, code, amount(quantity), expiry)));
        return jdbc.sql("SELECT id FROM inventory_batches WHERE source_line_id = :source")
                .param("source", source).query(UUID.class).single();
    }

    private BigDecimal batchQuantity(UUID id) {
        return jdbc.sql("SELECT quantity FROM inventory_batches WHERE id = :id")
                .param("id", id).query(BigDecimal.class).single();
    }

    private BigDecimal amount(String value) {
        return new BigDecimal(value);
    }
}
