package finance.core;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

public final class FinanceService {
    private static final class Account {
        final AccountStore.Snapshot saved;
        Wallet wallet;

        Account(AccountStore.Snapshot saved) { this.saved = saved; }
    }

    private final AccountStore store;
    private final WalletCodec codec;
    private final PasswordCodec passwords;
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    private String active;

    public FinanceService(AccountStore store, WalletCodec codec, PasswordCodec passwords) throws IOException {
        this.store = store;
        this.codec = codec;
        this.passwords = passwords;
        store.load().forEach((login, snapshot) -> accounts.put(login, new Account(snapshot)));
    }

    public void register(String login, String password) {
        if (!login.matches("[A-Za-z0-9_-]{3,32}")) {
            throw new IllegalArgumentException("Логин: 3–32 латинских буквы, цифры, дефиса или подчёркивания.");
        }
        if (password.length() < 8 || password.length() > 128) {
            throw new IllegalArgumentException("Пароль должен содержать 8–128 символов.");
        }
        if (accounts.containsKey(login)) throw new IllegalArgumentException("Логин уже занят.");
        accounts.put(login, new Account(new AccountStore.Snapshot(passwords.hash(password), codec.encode(new Wallet()))));
    }

    public void login(String login, String password) {
        Account account = accounts.get(login);
        if (account == null || password.length() > 128 || !passwords.matches(password, account.saved.passwordHash())) {
            throw new IllegalArgumentException("Неверный логин или пароль.");
        }
        open(account);
        active = login;
    }

    public String activeLogin() { return active; }
    public void logout() { active = null; }

    public Wallet wallet() {
        if (active == null) throw new IllegalArgumentException("Сначала войдите в аккаунт.");
        return accounts.get(active).wallet;
    }

    private Wallet open(Account account) {
        if (account.wallet == null) account.wallet = codec.decode(account.saved.wallet());
        return account.wallet;
    }

    public void replaceWallet(String snapshot) {
        wallet();
        accounts.get(active).wallet = codec.decode(snapshot);
    }

    public void transfer(String receiver, BigDecimal amount, LocalDate date) {
        Wallet senderWallet = wallet();
        Account recipient = accounts.get(receiver);
        if (recipient == null) throw new IllegalArgumentException("Получатель не найден.");
        if (receiver.equals(active)) throw new IllegalArgumentException("Перевод самому себе невозможен.");
        BigDecimal value = Wallet.money(amount, false);
        Objects.requireNonNull(date);
        if (senderWallet.total().balance().compareTo(value) < 0) {
            throw new IllegalArgumentException("Для перевода недостаточно средств.");
        }
        Wallet recipientWallet = open(recipient);
        senderWallet.add(new Wallet.Entry(Wallet.Kind.EXPENSE, Wallet.TRANSFERS, value, date, receiver));
        recipientWallet.add(new Wallet.Entry(Wallet.Kind.INCOME, Wallet.TRANSFERS, value, date, active));
    }

    public void save() throws IOException {
        Map<String, AccountStore.Snapshot> snapshots = new LinkedHashMap<>();
        accounts.forEach((login, account) -> snapshots.put(login, account.wallet == null ? account.saved
            : new AccountStore.Snapshot(account.saved.passwordHash(), codec.encode(account.wallet))));
        store.save(snapshots);
    }
}
