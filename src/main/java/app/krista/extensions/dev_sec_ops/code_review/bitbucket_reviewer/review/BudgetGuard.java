package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The monthly spend hard stop.
 *
 * Month-to-date is recomputed from the store rather than held as a counter, so a restart cannot
 * reset the budget. The month boundary is the first of the calendar month in UTC.
 *
 * Note the interaction with unconfigured pricing: with all rates at 0 every review costs 0.00 and
 * the budget never trips. {@link #pricingUnconfiguredWarning()} lets the caller say so out loud
 * rather than leaving an admin believing a cap is being enforced when it is not.
 */
public final class BudgetGuard {

    private static final Logger LOG = LoggerFactory.getLogger(BudgetGuard.class);
    private static final long ONE_DAY_MILLIS = 24L * 60L * 60L * 1000L;

    private final ReviewStore reviewStore;
    private final double monthlyBudgetUsd;
    private final boolean pricingConfigured;
    private final AtomicLong lastWarnedAt = new AtomicLong(0L);

    public BudgetGuard(ReviewStore reviewStore, double monthlyBudgetUsd, boolean pricingConfigured) {

        this.reviewStore = reviewStore;
        this.monthlyBudgetUsd = monthlyBudgetUsd;
        this.pricingConfigured = pricingConfigured;
    }

    public double monthToDateSpendUsd(long nowEpochMillis) {

        List<ReviewRecord> thisMonth = reviewStore.findSince(startOfMonthUtc(nowEpochMillis));
        double total = 0.0d;
        for (ReviewRecord record : thisMonth) {

            total += record.costUsd();
        }
        return total;
    }

    public boolean isExceeded(long nowEpochMillis) {

        if (monthlyBudgetUsd <= 0.0d) {

            return false;
        }
        return monthToDateSpendUsd(nowEpochMillis) >= monthlyBudgetUsd;
    }

    /** Emits at most one WARN per day, as the requirement specifies. */
    public void warnBudgetExceededOncePerDay(long nowEpochMillis) {

        long last = lastWarnedAt.get();
        if (nowEpochMillis - last < ONE_DAY_MILLIS) {

            return;
        }
        if (lastWarnedAt.compareAndSet(last, nowEpochMillis)) {

            LOG.warn("Monthly token budget of ${} exceeded (month-to-date ${}). Reviews are being skipped "
                            + "with reason BUDGET until the next calendar month or until the budget is raised.",
                    monthlyBudgetUsd, String.format(java.util.Locale.ROOT, "%.2f",
                            monthToDateSpendUsd(nowEpochMillis)));
        }
    }

    public double monthlyBudgetUsd() {

        return monthlyBudgetUsd;
    }

    public java.util.Optional<String> pricingUnconfiguredWarning() {

        if (pricingConfigured || monthlyBudgetUsd <= 0.0d) {

            return java.util.Optional.empty();
        }
        return java.util.Optional.of(
                "A Monthly Token Budget is set but no USD/MTok rates are configured, so every review costs "
                        + "$0.00 and the budget can never trip. Fill in the per-model rate fields on the Setup tab.");
    }

    public static long startOfMonthUtc(long nowEpochMillis) {

        return Instant.ofEpochMilli(nowEpochMillis)
                .atOffset(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.DAYS)
                .withDayOfMonth(1)
                .toInstant()
                .toEpochMilli();
    }
}
