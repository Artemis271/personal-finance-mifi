package finance.infra;

import finance.core.Wallet;
import finance.core.WalletCodec;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Set;

public final class CsvWalletCodec implements WalletCodec {
    private static final String HEADER = "v1;category;amount;date;peer";

    @Override
    public String encode(Wallet wallet) {
        StringBuilder output = new StringBuilder(HEADER).append('\n');
        wallet.categories().forEach(category -> output.append("CATEGORY;").append(category).append(";;;\n"));
        wallet.budgets().forEach((category, amount) -> output.append("BUDGET;").append(category)
            .append(';').append(amount.toPlainString()).append(";;\n"));
        wallet.entries().forEach(entry -> output.append(entry.kind()).append(';').append(entry.category())
            .append(';').append(entry.amount().toPlainString()).append(';').append(entry.date()).append(';')
            .append(entry.peer()).append('\n'));
        return output.toString();
    }

    @Override
    public Wallet decode(String snapshot) {
        var lines = snapshot.lines().toList();
        if (lines.isEmpty() || !lines.getFirst().equals(HEADER)) {
            throw new IllegalArgumentException("Неизвестный формат снимка CSV.");
        }
        Wallet wallet = new Wallet();
        Set<String> declared = new HashSet<>();
        for (int i = 1; i < lines.size(); i++) {
            try {
                String[] row = lines.get(i).split(";", -1);
                if (row.length != 5 || !row[1].equals(row[1].strip())) throw new IllegalArgumentException();
                switch (row[0]) {
                    case "CATEGORY" -> {
                        if (!declared.add(row[1]) || !row[2].isEmpty() || !row[3].isEmpty() || !row[4].isEmpty()) {
                            throw new IllegalArgumentException();
                        }
                        if (!row[1].equals(Wallet.TRANSFERS)) wallet.addCategory(row[1]);
                    }
                    case "BUDGET" -> {
                        if (!row[3].isEmpty() || !row[4].isEmpty() || wallet.budgets().containsKey(row[1])) {
                            throw new IllegalArgumentException();
                        }
                        wallet.setBudget(row[1], new BigDecimal(row[2]));
                    }
                    case "INCOME", "EXPENSE" -> {
                        if (!row[4].isEmpty() && (!row[1].equals(Wallet.TRANSFERS) || !row[4].matches("[A-Za-z0-9_-]{3,32}"))) {
                            throw new IllegalArgumentException();
                        }
                        wallet.add(new Wallet.Entry(Wallet.Kind.valueOf(row[0]), row[1], new BigDecimal(row[2]),
                            LocalDate.parse(row[3]), row[4]));
                    }
                    default -> throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException | DateTimeParseException error) {
                throw new IllegalArgumentException("Некорректная строка CSV №" + (i + 1), error);
            }
        }
        return wallet;
    }
}
