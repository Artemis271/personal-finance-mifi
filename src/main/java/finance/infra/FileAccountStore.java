package finance.infra;

import finance.core.AccountStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class FileAccountStore implements AccountStore {
    private static final String HEADER = "personal-finance-v1";
    private final Path path;

    public FileAccountStore(Path path) { this.path = path; }

    @Override
    public Map<String, Snapshot> load() throws IOException {
        Map<String, Snapshot> accounts = new LinkedHashMap<>();
        List<String> lines;
        try {
            lines = Files.readAllLines(path);
        } catch (NoSuchFileException ignored) {
            return accounts;
        }
        try {
            if (lines.isEmpty() || !lines.getFirst().equals(HEADER)) throw new IllegalArgumentException();
            for (String line : lines.subList(1, lines.size())) {
                String[] parts = line.split("\t", -1);
                if (parts.length != 3 || !parts[0].matches("[A-Za-z0-9_-]{3,32}") || accounts.containsKey(parts[0])) {
                    throw new IllegalArgumentException();
                }
                String wallet = new String(Base64.getDecoder().decode(parts[2]), StandardCharsets.UTF_8);
                accounts.put(parts[0], new Snapshot(parts[1], wallet));
            }
        } catch (IllegalArgumentException error) {
            throw new IOException("Файл аккаунтов повреждён.", error);
        }
        return accounts;
    }

    @Override
    public void save(Map<String, Snapshot> accounts) throws IOException {
        StringBuilder output = new StringBuilder(HEADER).append('\n');
        accounts.forEach((login, snapshot) -> output.append(login).append('\t').append(snapshot.passwordHash())
            .append('\t').append(Base64.getEncoder().encodeToString(snapshot.wallet().getBytes(StandardCharsets.UTF_8)))
            .append('\n'));
        AtomicFiles.write(path, output.toString());
    }
}
