package finance.cli;

import finance.core.FinanceService;
import finance.core.Wallet;
import finance.core.WalletCodec;
import java.io.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

public final class FinanceCli {
    private static final String HELP = """
        help | exit | logout | categories | history
        register <логин>          Создать аккаунт, пароль вводится отдельно
        login <логин>             Войти в аккаунт
        category <имя>            Добавить категорию
        rename <старое> | <новое> Переименовать категорию вместе с операциями и бюджетом
        budget <категория> | <сумма>     Задать или изменить бюджет
        unbudget <категория>            Снять бюджет
        income <категория> | <сумма> [| <дата>]
        expense <категория> | <сумма> [| <дата>]
        transfer <логин> | <сумма>
        report [категории/ * | с/ * | по/ *]
        report-file <путь>        Сохранить полную сводку в новый текстовый файл
        export <путь>             Сохранить полный снимок в новый CSV
        import <путь>             Заменить текущий кошелёк снимком после подтверждения

        Примеры:
          expense Еда | 500,50 | 2026-11-25
          report Еда,Такси | 2026-11-01 | *
        """;

    private final FinanceService service;
    private final WalletCodec codec;
    private final BufferedReader input;
    private final PrintStream output;
    private final Console console;

    public FinanceCli(FinanceService service, WalletCodec codec, BufferedReader input, PrintStream output, Console console) {
        this.service = service;
        this.codec = codec;
        this.input = input;
        this.output = output;
        this.console = console;
    }

    public void run() throws IOException {
        output.println("Личные финансы. Список команд: help");
        while (true) {
            String login = service.activeLogin();
            String line = read(login == null ? "> " : login + "> ");
            if (line == null) {
                service.save();
                return;
            }
            if (line.isBlank()) continue;
            String[] parts = line.strip().split("\\s+", 2);
            String argument = parts.length == 2 ? parts[1].strip() : "";
            try {
                if (parts[0].equals("exit")) {
                    noArguments(argument);
                    service.save();
                    return;
                }
                execute(parts[0], argument);
            } catch (IllegalArgumentException | IOException error) {
                output.println("Ошибка: " + error.getMessage());
            }
        }
    }

    private void execute(String command, String argument) throws IOException {
        switch (command) {
            case "help" -> {
                noArguments(argument);
                output.print(HELP);
            }
            case "register", "login" -> {
                String login = required(argument);
                String password = readPassword();
                if (password == null) return;
                if (command.equals("register")) {
                    service.register(login, password);
                    output.println("Аккаунт создан. Введите login " + login);
                } else {
                    service.login(login, password);
                    output.println("Вход выполнен.");
                }
            }
            case "logout" -> {
                noArguments(argument);
                service.wallet();
                service.logout();
                output.println("Вы вышли из аккаунта.");
            }
            case "category" -> {
                service.wallet().addCategory(required(argument));
                output.println("Категория создана.");
            }
            case "categories" -> {
                noArguments(argument);
                service.wallet().categories().forEach(output::println);
            }
            case "rename" -> {
                String[] fields = fields(argument, 2, 2);
                service.wallet().renameCategory(fields[0], fields[1]);
                output.println("Категория переименована.");
            }
            case "budget" -> {
                String[] fields = fields(argument, 2, 2);
                service.wallet().setBudget(fields[0], amount(fields[1]));
                changed("Бюджет сохранён.");
            }
            case "unbudget" -> {
                service.wallet().removeBudget(required(argument));
                output.println("Бюджет снят.");
            }
            case "income", "expense" -> {
                String[] fields = fields(argument, 2, 3);
                Wallet.Kind kind = command.equals("income") ? Wallet.Kind.INCOME : Wallet.Kind.EXPENSE;
                LocalDate date = fields.length == 3 ? date(fields[2]) : LocalDate.now();
                service.wallet().add(new Wallet.Entry(kind, fields[0], amount(fields[1]), date, ""));
                changed("Операция добавлена.");
            }
            case "transfer" -> {
                String[] fields = fields(argument, 2, 2);
                service.transfer(fields[0], amount(fields[1]), LocalDate.now());
                changed("Перевод выполнен.");
            }
            case "history" -> {
                noArguments(argument);
                var entries = service.wallet().entries();
                if (entries.isEmpty()) output.println("Операций пока нет.");
                entries.forEach(entry -> output.printf("%s | %s | %s | %s%s%n", entry.date(),
                    entry.kind() == Wallet.Kind.INCOME ? "Доход" : "Расход", entry.category(),
                    entry.amount().toPlainString(), entry.peer().isEmpty() ? "" : " | " + entry.peer()));
            }
            case "report" -> output.print(report(argument));
            case "report-file" -> writeNew(argument, report(""));
            case "export" -> writeNew(argument, codec.encode(service.wallet()));
            case "import" -> {
                service.wallet();
                String snapshot = Files.readString(Path.of(required(argument)));
                String answer = read("Заменить текущий кошелёк? Введите ДА: ");
                if ("ДА".equals(answer)) {
                    service.replaceWallet(snapshot);
                    changed("Снимок загружен.");
                } else {
                    output.println("Импорт отменён.");
                }
            }
            default -> output.println("Неизвестная команда. Введите help.");
        }
    }

    private String report(String argument) {
        Wallet wallet = service.wallet();
        if (argument.isEmpty()) return Reports.render(wallet, Set.of(), null, null);
        String[] fields = fields(argument, 1, 3);
        Set<String> categories = new LinkedHashSet<>();
        if (!fields[0].equals("*")) {
            for (String category : fields[0].split(",", -1)) categories.add(required(category));
        }
        LocalDate from = fields.length >= 2 && !fields[1].equals("*") ? date(fields[1]) : null;
        LocalDate to = fields.length == 3 && !fields[2].equals("*") ? date(fields[2]) : null;
        return Reports.render(wallet, categories, from, to);
    }

    private void changed(String message) {
        output.println(message);
        service.wallet().alerts().forEach(alert -> output.println("Внимание: " + alert));
    }

    private void writeNew(String argument, String content) throws IOException {
        var path = Path.of(required(argument));
        Files.writeString(path, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        output.println("Файл записан: " + path.toAbsolutePath());
    }

    private String read(String prompt) throws IOException {
        if (console != null) return console.readLine("%s", prompt);
        output.print(prompt);
        output.flush();
        return input.readLine();
    }

    private String readPassword() throws IOException {
        if (console == null) return read("Пароль: ");
        char[] password = console.readPassword("Пароль: ");
        if (password == null) return null;
        try {
            return new String(password);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private static String required(String value) {
        String stripped = value.strip();
        if (stripped.isEmpty()) throw new IllegalArgumentException("Не указан обязательный параметр. Введите help.");
        return stripped;
    }

    private static void noArguments(String value) {
        if (!value.isEmpty()) throw new IllegalArgumentException("Команда выполняется без параметров.");
    }

    private static String[] fields(String value, int min, int max) {
        String[] fields = value.split("\\|", -1);
        if (fields.length < min || fields.length > max) {
            throw new IllegalArgumentException("Проверьте число параметров и разделитель |. Введите help.");
        }
        return Arrays.stream(fields).map(FinanceCli::required).toArray(String[]::new);
    }

    private static BigDecimal amount(String value) {
        if (!value.matches("[0-9]{1,12}([.,][0-9]{1,2})?")) {
            throw new IllegalArgumentException("Введите число с точностью до двух знаков после запятой.");
        }
        return new BigDecimal(value.replace(',', '.'));
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("Введите существующую дату в формате ГГГГ-ММ-ДД.", error);
        }
    }
}
