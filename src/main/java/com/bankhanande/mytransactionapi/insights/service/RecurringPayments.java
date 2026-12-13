package com.bankhanande.mytransactionapi.insights.service;

import com.bankhanande.mytransactionapi.insights.config.InsightsProperties.Recurring;
import com.bankhanande.mytransactionapi.insights.dto.RecurringDto.CurrencyRecurring;
import com.bankhanande.mytransactionapi.insights.dto.RecurringDto.RecurringPayment;
import com.bankhanande.mytransactionapi.insights.repository.PaymentPatternsRepository.PaymentRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Finds recurring payments in a client's payments. A merchant's payments are recurring when, after dropping those
 * more than the tolerance away from the typical (median) amount:
 * <ul>
 * <li>they fall in at least minMonths different months, and</li>
 * <li>there are at most 1.5 of them per month on average, so a coffee bought most days at the same price isn't
 * mistaken for a subscription.</li>
 * </ul>
 */
public final class RecurringPayments {

    /** More payments per month than this is a habit, not a monthly payment. */
    private static final BigDecimal MAX_PER_MONTH = new BigDecimal("1.5");

    private RecurringPayments() {}

    /** Recurring payments per currency, in the order the currencies first appear. Payments are oldest first. */
    public static List<CurrencyRecurring> find(List<PaymentRow> payments, Recurring settings, LocalDate today) {
        Map<String, Map<String, List<PaymentRow>>> byCurrencyAndMerchant = payments.stream()
                .collect(Collectors.groupingBy(
                        PaymentRow::currency,
                        TreeMap::new,
                        Collectors.groupingBy(PaymentRow::merchant, LinkedHashMap::new, Collectors.toList())));
        List<CurrencyRecurring> currencies = new ArrayList<>();
        byCurrencyAndMerchant.forEach((currency, byMerchant) -> {
            List<RecurringPayment> found = byMerchant.values().stream()
                    .map(merchantPayments -> recurring(merchantPayments, settings, today))
                    .flatMap(Optional::stream)
                    .sorted(Comparator.comparing(RecurringPayment::typicalAmount)
                            .reversed()
                            .thenComparing(RecurringPayment::merchant))
                    .toList();
            if (!found.isEmpty()) {
                BigDecimal activeTotal = found.stream()
                        .filter(RecurringPayment::active)
                        .map(RecurringPayment::typicalAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                currencies.add(new CurrencyRecurring(currency, activeTotal, found));
            }
        });
        return currencies;
    }

    /** One merchant's payments as a recurring payment, if they are one. */
    static Optional<RecurringPayment> recurring(List<PaymentRow> payments, Recurring settings, LocalDate today) {
        BigDecimal typical = median(payments.stream().map(PaymentRow::amount).toList());
        BigDecimal allowed = typical.multiply(settings.amountTolerance());
        List<PaymentRow> matching = payments.stream()
                .filter(p -> p.amount().subtract(typical).abs().compareTo(allowed) <= 0)
                .toList();
        Set<YearMonth> months =
                matching.stream().map(p -> YearMonth.from(p.date())).collect(Collectors.toSet());
        if (months.size() < settings.minMonths()
                || BigDecimal.valueOf(matching.size())
                                .compareTo(MAX_PER_MONTH.multiply(BigDecimal.valueOf(months.size())))
                        > 0) {
            return Optional.empty();
        }
        PaymentRow first = matching.getFirst();
        PaymentRow last = matching.getLast();
        boolean active = !last.date().isBefore(today.minusDays(settings.lapsedAfterDays()));
        return Optional.of(new RecurringPayment(
                last.merchant(),
                last.category(),
                median(matching.stream().map(PaymentRow::amount).toList()),
                last.amount(),
                months.size(),
                matching.size(),
                first.date(),
                last.date(),
                last.date().plusMonths(1),
                active));
    }

    /** The middle amount, or the average of the two middle amounts. */
    static BigDecimal median(List<BigDecimal> amounts) {
        List<BigDecimal> sorted = amounts.stream().sorted().toList();
        int middle = sorted.size() / 2;
        return (sorted.size() % 2 == 1)
                ? sorted.get(middle)
                : sorted.get(middle - 1).add(sorted.get(middle)).divide(BigDecimal.TWO, 4, RoundingMode.HALF_UP);
    }
}
