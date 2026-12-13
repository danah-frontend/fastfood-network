package org.fastfood.outbox.infrastructure;

import org.fastfood.analytics.application.AnalyticsUnavailable;
import org.fastfood.outbox.application.ExportOrderCompletions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "fastfood.analytics.sync.enabled", havingValue = "true", matchIfMissing = true)
class OrderCompletionExportJob {
    private static final Logger LOG = LoggerFactory.getLogger(OrderCompletionExportJob.class);

    private final ExportOrderCompletions exporter;

    OrderCompletionExportJob(ExportOrderCompletions exporter) {
        this.exporter = exporter;
    }

    @Scheduled(fixedDelayString = "${fastfood.analytics.sync.delay-ms}")
    void export() {
        try {
            exporter.exportNextBatch();
        } catch (AnalyticsUnavailable failure) {
            LOG.warn("ClickHouse export failed; pending completions will be retried", failure);
        }
    }
}
