package com.bankhanande.mytransactionapi.insights.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bankhanande.mytransactionapi.category.dto.CategoryDto;
import com.bankhanande.mytransactionapi.insights.config.InsightsProperties.Recurring;
import com.bankhanande.mytransactionapi.insights.dto.RecurringDto.CurrencyRecurring;
import com.bankhanande.mytransactionapi.insights.repository.PaymentPatternsRepository.PaymentRow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecurringPaymentsTests {

    private static final Recurring SETTINGS = new Recurring(6, 3, new BigDecimal("0.10"), 40);

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    private static final CategoryDto ENTERTAINMENT = new CategoryDto("ENTERTAINMENT", "Entertainment");

    @Test
    void needsTheMinimumNumberOfMonths() {
        assertThat(RecurringPayments.recurring(monthly("199", 2), SETTINGS, TODAY))
                .isEmpty();
        assertThat(RecurringPayments.recurring(monthly("199", 3), SETTINGS, TODAY))
                .isPresent();
    }

    @Test
    void allowsAmountsWithinTheTolerance() {
        List<PaymentRow> payments = List.of(
                payment("100.00", "2026-09-05"), payment("109.00", "2026-10-05"), payment("91.00", "2026-11-05"));

        assertThat(RecurringPayments.recurring(payments, SETTINGS, TODAY)).hasValueSatisfying(recurring -> {
            assertThat(recurring.typicalAmount()).isEqualByComparingTo("100");
            assertThat(recurring.timesPaid()).isEqualTo(3);
        });
    }

    @Test
    void leavesOutAPaymentFarFromTheTypicalAmount() {
        List<PaymentRow> payments = new ArrayList<>(monthly("199", 3));
        payments.add(payment("450.00", "2026-11-20"));

        assertThat(RecurringPayments.recurring(payments, SETTINGS, TODAY)).hasValueSatisfying(recurring -> {
            assertThat(recurring.timesPaid()).isEqualTo(3);
            assertThat(recurring.lastAmount()).isEqualByComparingTo("199");
        });
    }

    @Test
    void ignoresPaymentsMadeMoreThanAboutOnceAMonth() {
        List<PaymentRow> payments = new ArrayList<>(monthly("35", 3));
        payments.addAll(monthly("35", 3).stream()
                .map(p -> payment("35", p.date().plusDays(1).toString()))
                .toList());

        // Two a month for three months
        assertThat(RecurringPayments.recurring(sortedByDate(payments), SETTINGS, TODAY))
                .isEmpty();
    }

    @Test
    void isActiveUntilItHasNotBeenPaidForTheLapsedDays() {
        // Last paid 12 November: 30 days before today
        assertThat(RecurringPayments.recurring(monthly("199", 3), SETTINGS, TODAY))
                .hasValueSatisfying(recurring -> {
                    assertThat(recurring.active()).isTrue();
                    assertThat(recurring.nextExpected()).isEqualTo(LocalDate.of(2026, 12, 12));
                });
        assertThat(RecurringPayments.recurring(monthly("199", 3), SETTINGS, LocalDate.of(2026, 12, 23)))
                .hasValueSatisfying(recurring -> assertThat(recurring.active()).isFalse());
    }

    @Test
    void takesTheMiddleAmountOrTheAverageOfTheTwoMiddleAmounts() {
        assertThat(RecurringPayments.median(amounts("3", "1", "2"))).isEqualByComparingTo("2");
        assertThat(RecurringPayments.median(amounts("4", "1", "3", "2"))).isEqualByComparingTo("2.5");
    }

    @Test
    void groupsByCurrencyAndAddsUpOnlyActivePayments() {
        List<PaymentRow> payments = new ArrayList<>(monthly("199", 3));
        monthly("50", 3)
                .forEach(p -> payments.add(new PaymentRow("USD", "SPOTIFY", p.amount(), p.date(), ENTERTAINMENT)));

        List<CurrencyRecurring> currencies = RecurringPayments.find(payments, SETTINGS, TODAY);

        assertThat(currencies).extracting(CurrencyRecurring::currency).containsExactly("USD", "ZAR");
        assertThat(currencies.get(1).activeMonthlyTotal()).isEqualByComparingTo("199");
    }

    /** One payment on the 12th of each of the last months, the latest on 12 November. */
    private static List<PaymentRow> monthly(String amount, int months) {
        List<PaymentRow> payments = new ArrayList<>();
        for (int monthsAgo = months; monthsAgo >= 1; monthsAgo--) {
            payments.add(payment(amount, TODAY.minusMonths(monthsAgo).toString()));
        }
        return payments;
    }

    private static PaymentRow payment(String amount, String date) {
        return new PaymentRow("ZAR", "NETFLIX.COM", new BigDecimal(amount), LocalDate.parse(date), ENTERTAINMENT);
    }

    private static List<PaymentRow> sortedByDate(List<PaymentRow> payments) {
        return payments.stream().sorted((a, b) -> a.date().compareTo(b.date())).toList();
    }

    private static List<BigDecimal> amounts(String... values) {
        return java.util.Arrays.stream(values).map(BigDecimal::new).toList();
    }
}
