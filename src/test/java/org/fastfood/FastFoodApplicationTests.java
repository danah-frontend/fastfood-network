package org.fastfood;

import java.math.BigDecimal;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"fastfood.analytics.sync.enabled=false", "fastfood.inventory.expiry.enabled=false"})
@AutoConfigureMockMvc
class FastFoodApplicationTests {
	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void homeLinksToAllSections() throws Exception {
		mvc.perform(get("/"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("href=\"/orders\"")))
				.andExpect(content().string(containsString("href=\"/purchasing\"")))
				.andExpect(content().string(containsString("href=\"/inventory\"")))
				.andExpect(content().string(containsString("href=\"/analytics\"")));
	}

	@Test
	void createsEmptyDraft() throws Exception {
		var response = mvc.perform(post("/orders"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("DRAFT"))
				.andReturn().getResponse();
		UUID orderId = UUID.fromString(JsonPath.read(response.getContentAsString(), "$.id"));

		assertThat(jdbc.sql("SELECT status FROM customer_orders WHERE id = :id")
				.param("id", orderId).query(String.class).single()).isEqualTo("DRAFT");
		assertThat(jdbc.sql("SELECT count(*) FROM customer_order_items WHERE order_id = :id")
				.param("id", orderId).query(Long.class).single()).isZero();
	}

	@Test
	void persistsDraftAndItsItems() throws Exception {
		var response = mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content("""
				{"items": [
				    {"name": "Burger", "quantity": 2, "unitPrice": 245.50},
				    {"name": "Fries", "quantity": 1, "unitPrice": 99.90}
				]}
				"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("DRAFT"))
				.andReturn().getResponse();
		UUID orderId = UUID.fromString(JsonPath.read(response.getContentAsString(), "$.id"));

		assertThat(jdbc.sql("SELECT status FROM customer_orders WHERE id = :id")
				.param("id", orderId).query(String.class).single()).isEqualTo("DRAFT");
		assertThat(jdbc.sql("""
				SELECT name, quantity, unit_price FROM customer_order_items
				WHERE order_id = :id ORDER BY line_number
				""").param("id", orderId).query((rs, row) ->
					new SavedItem(rs.getString("name"), rs.getInt("quantity"), rs.getBigDecimal("unit_price")))
				.list()).containsExactly(
						new SavedItem("Burger", 2, new BigDecimal("245.50")),
						new SavedItem("Fries", 1, new BigDecimal("99.90")));
	}

	@Test
	void rejectsItemWithInvalidQuantity() throws Exception {
		mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content("""
				{"items": [{"name": "Burger", "quantity": 0, "unitPrice": 245.50}]}
				"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void placesNonEmptyDraft() throws Exception {
		UUID orderId = createDraftWithItem();

		mvc.perform(post("/orders/{id}/place", orderId))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(orderId.toString()))
				.andExpect(jsonPath("$.status").value("PLACED"));

		assertThat(savedOrderStatus(orderId)).isEqualTo("PLACED");
	}

	@Test
	void rejectsPlacementOfEmptyDraft() throws Exception {
		var draft = mvc.perform(post("/orders"))
				.andExpect(status().isCreated())
				.andReturn().getResponse();
		UUID orderId = UUID.fromString(JsonPath.read(draft.getContentAsString(), "$.id"));

		mvc.perform(post("/orders/{id}/place", orderId))
				.andExpect(status().isConflict());

		assertThat(savedOrderStatus(orderId)).isEqualTo("DRAFT");
	}

	@Test
	void rejectsRepeatedPlacement() throws Exception {
		UUID orderId = createDraftWithItem();
		mvc.perform(post("/orders/{id}/place", orderId))
				.andExpect(status().isOk());

		mvc.perform(post("/orders/{id}/place", orderId))
				.andExpect(status().isConflict());

		assertThat(savedOrderStatus(orderId)).isEqualTo("PLACED");
	}

	@Test
	void returnsNotFoundWhenPlacingUnknownOrder() throws Exception {
		mvc.perform(post("/orders/{id}/place", UUID.randomUUID()))
				.andExpect(status().isNotFound());
	}

	@Test
	void editsDraftThroughBrowserAndKeepsMenuPrice() throws Exception {
		var draft = mvc.perform(post("/orders/drafts"))
				.andExpect(status().is3xxRedirection())
				.andReturn().getResponse();
		String orderUrl = draft.getRedirectedUrl();
		UUID orderId = UUID.fromString(orderUrl.substring("/orders/".length()));

		mvc.perform(get(orderUrl)).andExpect(status().isOk())
				.andExpect(content().string(containsString("Картофель фри")));
		mvc.perform(post(orderUrl + "/lines").param("dishCode", "burger").param("quantity", "1"))
				.andExpect(status().is3xxRedirection());
		mvc.perform(post(orderUrl + "/lines").param("dishCode", "fries").param("quantity", "1"))
				.andExpect(status().is3xxRedirection());
		var lines = savedLineIds(orderId);
		assertThat(lines).hasSize(2);
		mvc.perform(post(orderUrl + "/lines/{lineId}/quantity", lines.get(0)).param("quantity", "3"))
				.andExpect(status().is3xxRedirection());
		mvc.perform(post(orderUrl + "/lines/{lineId}/remove", lines.get(1)))
				.andExpect(status().is3xxRedirection());

		assertThat(savedLineIds(orderId)).containsExactly(lines.get(0));
		assertThat(jdbc.sql("SELECT quantity FROM customer_order_items WHERE line_id = :id")
				.param("id", lines.get(0)).query(Integer.class).single()).isEqualTo(3);
		assertThat(jdbc.sql("SELECT unit_price FROM customer_order_items WHERE line_id = :id")
				.param("id", lines.get(0)).query(BigDecimal.class).single()).isEqualByComparingTo("245.50");

		mvc.perform(post(orderUrl + "/send")).andExpect(status().is3xxRedirection());
		mvc.perform(get("/orders")).andExpect(status().isOk())
				.andExpect(content().string(containsString("Кухонная доска")))
				.andExpect(content().string(containsString(orderId.toString())));
		mvc.perform(post(orderUrl + "/lines/{lineId}/quantity", lines.get(0)).param("quantity", "7"))
				.andExpect(flash().attributeExists("orderError"));
		assertThat(jdbc.sql("SELECT quantity FROM customer_order_items WHERE line_id = :id")
				.param("id", lines.get(0)).query(Integer.class).single()).isEqualTo(3);
	}

	@Test
	void rejectsAddingAndRemovingLinesAfterPlacement() throws Exception {
		UUID id = createDraftWithItem();
		var lines = savedLineIds(id);
		mvc.perform(post("/orders/{id}/place", id)).andExpect(status().isOk());
		mvc.perform(post("/orders/{id}/lines", id).param("dishCode", "fries").param("quantity", "1"))
				.andExpect(flash().attributeExists("orderError"));
		mvc.perform(post("/orders/{id}/lines/{lineId}/remove", id, lines.getFirst()))
				.andExpect(flash().attributeExists("orderError"));
		assertThat(savedLineIds(id)).isEqualTo(lines);
		assertThat(savedOrderStatus(id)).isEqualTo("PLACED");
	}

	@Test
	void issuesOnlyAfterEveryLineIsReadyAndRecordsCompletionOnce() throws Exception {
		UUID orderId = createDraftWithItem();
		String orderUrl = "/orders/" + orderId;
		mvc.perform(post(orderUrl + "/lines").param("dishCode", "fries").param("quantity", "2"))
				.andExpect(status().is3xxRedirection());
		var lines = savedLineIds(orderId);
		mvc.perform(post(orderUrl + "/start")).andExpect(flash().attributeExists("orderError"));
		mvc.perform(post(orderUrl + "/send")).andExpect(status().is3xxRedirection());
		mvc.perform(post(orderUrl + "/start")).andExpect(status().is3xxRedirection());
		assertThat(savedOrderStatus(orderId)).isEqualTo("COOKING");
		mvc.perform(post(orderUrl + "/cancel")).andExpect(flash().attributeExists("orderError"));

		mvc.perform(post(orderUrl + "/lines/{lineId}/ready", lines.get(0)))
				.andExpect(status().is3xxRedirection());
		assertThat(savedOrderStatus(orderId)).isEqualTo("COOKING");
		assertThat(jdbc.sql("SELECT ready FROM customer_order_items WHERE line_id = :id")
				.param("id", lines.get(0)).query(Boolean.class).single()).isTrue();
		mvc.perform(post(orderUrl + "/lines/{lineId}/ready", lines.get(0)))
				.andExpect(flash().attributeExists("orderError"));
		mvc.perform(post(orderUrl + "/complete")).andExpect(flash().attributeExists("orderError"));
		assertThat(completionCount(orderId)).isZero();

		mvc.perform(post(orderUrl + "/lines/{lineId}/ready", lines.get(1)))
				.andExpect(status().is3xxRedirection());
		assertThat(savedOrderStatus(orderId)).isEqualTo("READY");
		mvc.perform(get(orderUrl)).andExpect(status().isOk())
				.andExpect(content().string(containsString("Выдать заказ")));
		mvc.perform(post(orderUrl + "/complete")).andExpect(status().is3xxRedirection());
		mvc.perform(post(orderUrl + "/complete")).andExpect(flash().attributeExists("orderError"));

		assertThat(savedOrderStatus(orderId)).isEqualTo("COMPLETED");
		assertThat(completionCount(orderId)).isOne();
		assertThat(jdbc.sql("SELECT total_amount FROM customer_order_completions WHERE order_id = :id")
				.param("id", orderId).query(BigDecimal.class).single()).isEqualByComparingTo("445.30");
		mvc.perform(get("/orders")).andExpect(status().isOk())
				.andExpect(content().string(containsString("История")))
				.andExpect(content().string(containsString("Выдан")));
	}

	@Test
	void cancelsDraftAndPlacedOrderBeforeCooking() throws Exception {
		UUID draftId = createDraftWithItem();
		UUID placedId = createDraftWithItem();
		mvc.perform(post("/orders/{id}/place", placedId)).andExpect(status().isOk());

		for (UUID orderId : java.util.List.of(draftId, placedId)) {
			mvc.perform(post("/orders/{id}/cancel", orderId)).andExpect(status().is3xxRedirection());
			assertThat(savedOrderStatus(orderId)).isEqualTo("CANCELLED");
			mvc.perform(post("/orders/{id}/start", orderId)).andExpect(flash().attributeExists("orderError"));
			assertThat(completionCount(orderId)).isZero();
		}
		mvc.perform(get("/orders")).andExpect(status().isOk())
				.andExpect(content().string(containsString("Отменён")));
	}

	private java.util.List<UUID> savedLineIds(UUID orderId) {
		return jdbc.sql("SELECT line_id FROM customer_order_items WHERE order_id = :id ORDER BY line_number")
				.param("id", orderId).query(UUID.class).list();
	}

	private long completionCount(UUID orderId) {
		return jdbc.sql("SELECT count(*) FROM customer_order_completions WHERE order_id = :id")
				.param("id", orderId).query(Long.class).single();
	}

	private UUID createDraftWithItem() throws Exception {
		var draft = mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content("""
				{"items": [{"name": "Burger", "quantity": 1, "unitPrice": 245.50}]}
				"""))
				.andExpect(status().isCreated())
				.andReturn().getResponse();
		return UUID.fromString(JsonPath.read(draft.getContentAsString(), "$.id"));
	}

	private String savedOrderStatus(UUID orderId) {
		return jdbc.sql("SELECT status FROM customer_orders WHERE id = :id")
				.param("id", orderId).query(String.class).single();
	}

	private record SavedItem(String name, int quantity, BigDecimal unitPrice) {}
}
