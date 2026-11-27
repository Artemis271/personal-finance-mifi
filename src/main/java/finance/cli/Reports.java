package finance.cli;

import finance.core.Wallet;
import java.time.LocalDate;
import java.util.Set;

final class Reports {
    private Reports() {}

    static String render(Wallet wallet, Set<String> categories, LocalDate from, LocalDate to) {
        var total = wallet.summarize(categories, from, to);
        StringBuilder result = new StringBuilder();
        try (var out = new java.util.Formatter(result, java.util.Locale.ROOT)) {
            out.format("Доходы: %.2f | Расходы: %.2f | Баланс выборки: %.2f%n",
                total.income(), total.expense(), total.balance());
            if (total.income().signum() == 0 && total.expense().signum() == 0) {
                out.format("За выбранный период и категории операций нет.%n");
            }
            int width = wallet.categories().stream().mapToInt(String::length).max().orElse(12);
            String row = "%-" + Math.max(width, 12) + "s %16s %16s %16s %16s%n";
            out.format("%nБюджет и остаток рассчитаны за всё время.%n");
            out.format(row, "Категория", "Доход", "Расход", "Бюджет", "Остаток");
            for (String category : wallet.categories()) {
                if (!categories.isEmpty() && !categories.contains(category)) continue;
                var totals = wallet.summarize(Set.of(category), from, to);
                var budget = wallet.budgets().get(category);
                var remaining = budget == null ? null : budget.subtract(wallet.summarize(Set.of(category), null, null).expense());
                out.format(row, category, totals.income().toPlainString(), totals.expense().toPlainString(),
                    budget == null ? "—" : budget.toPlainString(), remaining == null ? "—" : remaining.toPlainString());
            }
        }
        return result.toString();
    }
}
