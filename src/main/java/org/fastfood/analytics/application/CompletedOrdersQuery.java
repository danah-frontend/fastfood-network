package org.fastfood.analytics.application;

import java.time.Instant;

public interface CompletedOrdersQuery {
    CompletedOrdersStats summarize(Instant startInclusive, Instant endExclusive);
}
