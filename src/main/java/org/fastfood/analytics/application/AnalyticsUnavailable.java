package org.fastfood.analytics.application;

public class AnalyticsUnavailable extends RuntimeException {
    public AnalyticsUnavailable(Throwable cause) {
        super("ClickHouse operation failed", cause);
    }
}
