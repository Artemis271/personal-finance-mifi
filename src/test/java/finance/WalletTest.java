package finance;

import finance.core.Wallet;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WalletTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 20);
    private final Wallet wallet = new Wallet();

    @BeforeEach void createCategories() {
        wallet.addCategory("Еда");
        wallet.addCategory("Такси");
        wallet.addCategory("Зарплата");
    }

    private void record(Wallet.Kind kind, String category, String amount, LocalDate date) {
        wallet.add(new Wallet.Entry(kind, category, new BigDecimal(amount), date, ""));
    }

    @Test void exactDecimalBalance() {
        record(Wallet.Kind.INCOME, "Зарплата", "0.30", DATE);
        record(Wallet.Kind.EXPENSE, "Еда", "0.10", DATE);
        assertEquals(new BigDecimal("0.20"), wallet.total().balance());
    }

    @Test void inclusivePeriodAcrossCategories() {
        record(Wallet.Kind.EXPENSE, "Еда", "100", DATE);
        record(Wallet.Kind.EXPENSE, "Такси", "20", DATE.plusDays(1));
        record(Wallet.Kind.EXPENSE, "Еда", "99", DATE.minusDays(1));
        var result = wallet.summarize(Set.of("Еда", "Такси"), DATE, DATE.plusDays(1));
        assertEquals(new BigDecimal("120.00"), result.expense());
    }

    @Test void rejectsUnknownCategoryInSelection() {
        assertThrows(IllegalArgumentException.class, () -> wallet.summarize(Set.of("Еда", "Отдых"), null, null));
    }

    @Test void rejectsReversedDates() {
        assertThrows(IllegalArgumentException.class, () -> wallet.summarize(Set.of(), DATE, DATE.minusDays(1)));
    }

    @Test void rejectsInvalidCategory() {
        assertThrows(IllegalArgumentException.class, () -> wallet.addCategory(" "));
        assertThrows(IllegalArgumentException.class, () -> wallet.addCategory("Еда"));
    }

    @Test void rejectsInvalidAmounts() {
        for (String amount : new String[]{"-1", "0", "1.001", "1000000000000"}) {
            assertThrows(IllegalArgumentException.class, () -> record(Wallet.Kind.EXPENSE, "Еда", amount, DATE));
        }
        assertTrue(wallet.entries().isEmpty());
    }

    @Test void renameMovesBudgetAndOperations() {
        wallet.setBudget("Еда", new BigDecimal("100"));
        record(Wallet.Kind.EXPENSE, "Еда", "90", DATE);
        wallet.renameCategory("Еда", "Продукты");
        assertFalse(wallet.categories().contains("Еда"));
        assertEquals("Продукты", wallet.entries().getFirst().category());
        assertEquals(new BigDecimal("100.00"), wallet.budgets().get("Продукты"));
    }

    @Test void editsAndRemovesBudget() {
        wallet.setBudget("Еда", BigDecimal.TEN);
        wallet.setBudget("Еда", BigDecimal.ZERO);
        assertEquals(new BigDecimal("0.00"), wallet.budgets().get("Еда"));
        wallet.removeBudget("Еда");
        assertFalse(wallet.budgets().containsKey("Еда"));
    }

    @Test void warnsAtThresholdAndWhenExceeded() {
        wallet.setBudget("Еда", new BigDecimal("100"));
        record(Wallet.Kind.EXPENSE, "Еда", "80", DATE);
        assertTrue(wallet.alerts().stream().anyMatch(message -> message.contains("80%")));
        record(Wallet.Kind.EXPENSE, "Еда", "21", DATE);
        assertTrue(wallet.alerts().stream().anyMatch(message -> message.contains("бюджет превышен на 1.00")));
        assertTrue(wallet.alerts().stream().anyMatch(message -> message.contains("Расходы превысили доходы")));
    }

    @Test void warnsAtZeroBalance() {
        assertTrue(wallet.alerts().contains("Баланс равен нулю."));
    }
}
