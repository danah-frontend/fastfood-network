package org.fastfood.inventory.infrastructure;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.fastfood.inventory.application.InventoryRepository.MovementKind;
import org.fastfood.inventory.application.InventoryCatalog;
import org.fastfood.inventory.application.InventoryWorkflow;
import org.fastfood.inventory.domain.StockRejected;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/inventory")
class InventoryPageController {
    private final InventoryWorkflow inventory;
    private final InventoryCatalog catalog;

    InventoryPageController(InventoryWorkflow inventory, InventoryCatalog catalog) {
        this.inventory = inventory;
        this.catalog = catalog;
    }

    @GetMapping
    String index(Model model) {
        var overview = catalog.overview();
        model.addAttribute("balances", overview.balances());
        model.addAttribute("batchesToWriteOff", overview.batchesToWriteOff());
        return "inventory/index";
    }

    @GetMapping("/{code}")
    String detail(@PathVariable String code, Model model) {
        try {
            var detail = inventory.detail(code);
            model.addAttribute("stock", detail);
            model.addAttribute("countable", detail.batches().stream().filter(batch -> batch.usableOn(detail.date()))
                    .toList());
            model.addAttribute("movementLabels", Map.of(
                    MovementKind.RECEIVED, "Поступление", MovementKind.CONSUMED, "Расход",
                    MovementKind.EXPIRED, "Списание просрочки", MovementKind.ADJUSTED, "Корректировка"));
            return "inventory/detail";
        } catch (StockRejected rejected) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, rejected.getMessage());
        }
    }

    @PostMapping("/write-off")
    String writeOff(RedirectAttributes redirect) {
        redirect.addFlashAttribute("inventoryNotice", "Списано просроченных партий: " + inventory.writeOffExpired());
        return "redirect:/inventory";
    }

    @PostMapping("/{code}/consume")
    String consume(@PathVariable String code, @RequestParam BigDecimal quantity, RedirectAttributes redirect) {
        return change(code, redirect, () -> inventory.consume(code, quantity));
    }

    @PostMapping("/{code}/stocktakes")
    String take(@PathVariable String code, @RequestParam long revision, @RequestParam List<UUID> batchId,
                @RequestParam List<BigDecimal> counted, RedirectAttributes redirect) {
        return change(code, redirect, () -> inventory.takeStock(code, revision, counts(batchId, counted)));
    }

    @PostMapping("/{code}/stocktakes/{id}/adjust")
    String adjust(@PathVariable String code, @PathVariable UUID id, RedirectAttributes redirect) {
        return change(code, redirect, () -> inventory.adjustStock(code, id));
    }

    private Map<UUID, BigDecimal> counts(List<UUID> ids, List<BigDecimal> amounts) {
        if (ids.size() != amounts.size()) {
            throw new IllegalArgumentException("Укажите фактический остаток каждой партии.");
        }
        Map<UUID, BigDecimal> counted = new HashMap<>();
        for (int index = 0; index < ids.size(); index++) {
            if (counted.put(ids.get(index), amounts.get(index)) != null) {
                throw new IllegalArgumentException("Каждую партию нужно посчитать один раз.");
            }
        }
        return counted;
    }

    private String change(String code, RedirectAttributes redirect, Runnable operation) {
        try {
            operation.run();
        } catch (StockRejected | IllegalArgumentException rejected) {
            redirect.addFlashAttribute("inventoryError", rejected.getMessage());
        }
        return "redirect:/inventory/" + code;
    }
}
