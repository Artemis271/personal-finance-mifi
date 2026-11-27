package finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public final class Wallet {
    public static final String TRANSFERS = "Переводы";
    public enum Kind { INCOME, EXPENSE }
    public record Entry(Kind kind, String category, BigDecimal amount, LocalDate date, String peer) {}
    public record Summary(BigDecimal income, BigDecimal expense) {
        public BigDecimal balance() { return income.subtract(expense); }
    }

    private final Set<String> categories = new LinkedHashSet<>();
    private final Map<String, BigDecimal> budgets = new LinkedHashMap<>();
    private final List<Entry> entries = new ArrayList<>();

    public Wallet() { categories.add(TRANSFERS); }

    public Set<String> categories() { return Collections.unmodifiableSet(categories); }
    public Map<String, BigDecimal> budgets() { return Collections.unmodifiableMap(budgets); }
    public List<Entry> entries() { return Collections.unmodifiableList(entries); }

    private static String categoryName(String name) {
        String value = name.strip();
        if (value.isEmpty() || value.equals("*") || value.length() > 80 || value.matches(".*[;,|\"\\p{Cntrl}].*")) {
            throw new IllegalArgumentException("Введите название категории длиной 1–80 символов без разделителей, кавычек и управляющих символов. Имя * зарезервировано.");
        }
        return value;
    }

    public void requireCategory(String name) {
        if (!categories.contains(name)) throw new IllegalArgumentException("Категория не найдена: " + name);
    }

    public void addCategory(String name) {
        if (!categories.add(categoryName(name))) throw new IllegalArgumentException("Категория уже существует.");
    }

    public void renameCategory(String oldName, String newName) {
        requireCategory(oldName);
        if (oldName.equals(TRANSFERS)) throw new IllegalArgumentException("Служебную категорию нельзя переименовать.");
        addCategory(newName);
        String replacement = categoryName(newName);
        categories.remove(oldName);
        BigDecimal budget = budgets.remove(oldName);
        if (budget != null) budgets.put(replacement, budget);
        entries.replaceAll(entry -> entry.category().equals(oldName)
            ? new Entry(entry.kind(), replacement, entry.amount(), entry.date(), entry.peer()) : entry);
    }

    public static BigDecimal money(BigDecimal amount, boolean allowZero) {
        BigDecimal value = amount.stripTrailingZeros();
        if (value.scale() > 2 || value.signum() < 0 || (!allowZero && value.signum() == 0)
                || value.compareTo(new BigDecimal("999999999999.99")) > 0) {
            throw new IllegalArgumentException("Введите допустимую сумму с точностью до копеек.");
        }
        return value.setScale(2);
    }

    public void setBudget(String category, BigDecimal amount) {
        requireCategory(category);
        budgets.put(category, money(amount, true));
    }

    public void removeBudget(String category) {
        requireCategory(category);
        if (budgets.remove(category) == null) throw new IllegalArgumentException("Для категории бюджет не задан.");
    }

    public void add(Entry entry) {
        requireCategory(entry.category());
        entries.add(new Entry(Objects.requireNonNull(entry.kind()), entry.category(),
            money(entry.amount(), false), Objects.requireNonNull(entry.date()), Objects.requireNonNull(entry.peer())));
    }

    public Summary summarize(Set<String> selected, LocalDate from, LocalDate to) {
        selected.forEach(this::requireCategory);
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("Начало периода позже конца.");
        BigDecimal income = BigDecimal.ZERO;
        BigDecimal expense = BigDecimal.ZERO;
        for (Entry entry : entries) {
            if (!selected.isEmpty() && !selected.contains(entry.category())) continue;
            if (from != null && entry.date().isBefore(from)) continue;
            if (to != null && entry.date().isAfter(to)) continue;
            switch (entry.kind()) {
                case INCOME -> income = income.add(entry.amount());
                case EXPENSE -> expense = expense.add(entry.amount());
            }
        }
        return new Summary(income, expense);
    }

    public Summary total() { return summarize(Set.of(), null, null); }

    public List<String> alerts() {
        List<String> messages = new ArrayList<>();
        budgets.forEach((category, limit) -> {
            BigDecimal spent = summarize(Set.of(category), null, null).expense();
            if (spent.compareTo(limit) > 0) {
                messages.add(category + ": бюджет превышен на " + spent.subtract(limit).toPlainString());
            } else if (limit.signum() > 0 && spent.compareTo(limit.multiply(new BigDecimal("0.80"))) >= 0) {
                messages.add(category + ": использовано не менее 80% бюджета.");
            }
        });
        BigDecimal balance = total().balance();
        if (balance.signum() < 0) messages.add("Расходы превысили доходы на " + balance.negate().toPlainString());
        if (balance.signum() == 0) messages.add("Баланс равен нулю.");
        return messages;
    }
}
