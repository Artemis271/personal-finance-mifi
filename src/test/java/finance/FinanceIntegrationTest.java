package finance;

import finance.cli.FinanceCli;
import finance.core.FinanceService;
import finance.core.Wallet;
import finance.infra.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FinanceIntegrationTest {
    private static final String PASSWORD = "example-password";
    private static final LocalDate DATE = LocalDate.of(2026, 11, 20);
    private final CsvWalletCodec codec = new CsvWalletCodec();
    @TempDir Path directory;

    private FinanceService service() throws IOException {
        return new FinanceService(new FileAccountStore(directory.resolve("accounts.db")), codec, new Pbkdf2Passwords());
    }

    private FinanceService fundedAccount() throws IOException {
        var finance = service();
        finance.register("alice", PASSWORD);
        finance.login("alice", PASSWORD);
        finance.wallet().addCategory("Зарплата");
        finance.wallet().add(new Wallet.Entry(Wallet.Kind.INCOME, "Зарплата", new BigDecimal("100"), DATE, ""));
        return finance;
    }

    @Test void credentialsAndAccountIsolation() throws IOException {
        var finance = fundedAccount();
        finance.register("bob", PASSWORD);
        assertThrows(IllegalArgumentException.class, () -> finance.login("bob", "wrong-password"));
        finance.login("bob", PASSWORD);
        assertTrue(finance.wallet().entries().isEmpty());
        finance.logout();
        assertThrows(IllegalArgumentException.class, finance::wallet);
    }

    @Test void rejectsDuplicateAndMalformedAccounts() throws IOException {
        var finance = fundedAccount();
        assertThrows(IllegalArgumentException.class, () -> finance.register("alice", PASSWORD));
        assertThrows(IllegalArgumentException.class, () -> finance.register("../alice", PASSWORD));
        assertThrows(IllegalArgumentException.class, () -> finance.register("bob", "short"));
    }

    @Test void loadsBothSidesOfTransferAfterRestart() throws IOException {
        var finance = fundedAccount();
        finance.register("bob", PASSWORD);
        finance.transfer("bob", new BigDecimal("30.10"), DATE);
        finance.save();

        var restored = service();
        restored.login("alice", PASSWORD);
        assertEquals(new BigDecimal("69.90"), restored.wallet().total().balance());
        assertEquals("bob", restored.wallet().entries().getLast().peer());
        restored.login("bob", PASSWORD);
        assertEquals(new BigDecimal("30.10"), restored.wallet().total().balance());
        assertEquals("alice", restored.wallet().entries().getLast().peer());
        assertFalse(Files.readString(directory.resolve("accounts.db")).contains(PASSWORD));
    }

    @Test void failedTransfersLeaveBalanceAndHistoryIntact() throws IOException {
        var finance = fundedAccount();
        finance.register("bob", PASSWORD);
        assertThrows(IllegalArgumentException.class, () -> finance.transfer("bob", new BigDecimal("101"), DATE));
        assertThrows(IllegalArgumentException.class, () -> finance.transfer("alice", BigDecimal.ONE, DATE));
        assertThrows(IllegalArgumentException.class, () -> finance.transfer("unknown", BigDecimal.ONE, DATE));
        assertEquals(1, finance.wallet().entries().size());
        finance.login("bob", PASSWORD);
        assertTrue(finance.wallet().entries().isEmpty());
    }

    @Test void roundTripSnapshotRestoresBudgetAndOperations() throws IOException {
        var finance = fundedAccount();
        finance.wallet().setBudget("Зарплата", new BigDecimal("25.30"));
        String snapshot = codec.encode(finance.wallet());
        finance.replaceWallet(codec.encode(new Wallet()));
        assertTrue(finance.wallet().entries().isEmpty());
        finance.replaceWallet(snapshot);
        assertEquals(snapshot, codec.encode(finance.wallet()));
    }

    @Test void malformedSnapshotDoesNotReplaceWallet() throws IOException {
        var finance = fundedAccount();
        String before = codec.encode(finance.wallet());
        assertThrows(IllegalArgumentException.class, () -> finance.replaceWallet(before + "EXPENSE;Зарплата;1;bad;\n"));
        assertEquals(before, codec.encode(finance.wallet()));
    }

    @Test void cliAlertsReportsAndFileExports() throws IOException {
        String script = """
            register alice
            example-password
            login alice
            example-password
            category Еда
            budget Еда | 100
            expense Еда | 80,25 | 2026-11-20
            expense Еда | 21 | 2026-11-20
            report Неизвестная
            report Еда | 2026-11-20 | 2026-11-20
            report-file %s
            export %s
            exit
            """.formatted(directory.resolve("report.txt"), directory.resolve("wallet.csv"));
        var output = new ByteArrayOutputStream();
        new FinanceCli(service(), codec, new BufferedReader(new StringReader(script)),
            new PrintStream(output, true, StandardCharsets.UTF_8), null).run();
        String console = output.toString(StandardCharsets.UTF_8);
        assertTrue(console.contains("80%"));
        assertTrue(console.contains("бюджет превышен на 1.25"));
        assertTrue(console.contains("Категория не найдена"));
        assertTrue(Files.readString(directory.resolve("report.txt")).contains("-1.25"));
        assertEquals(new BigDecimal("101.25"), codec.decode(Files.readString(directory.resolve("wallet.csv"))).total().expense());
        var restored = service();
        restored.login("alice", PASSWORD);
        assertEquals(2, restored.wallet().entries().size());
    }
}
