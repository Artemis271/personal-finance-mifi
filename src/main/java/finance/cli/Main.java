package finance.cli;

import finance.core.FinanceService;
import finance.infra.CsvWalletCodec;
import finance.infra.FileAccountStore;
import finance.infra.Pbkdf2Passwords;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        if (args.length > 1) {
            System.err.println("Использование: java -jar personal-finance.jar [папка данных]");
            System.exit(1);
        }
        Path data = Path.of(args.length == 1 ? args[0] : "data");
        try {
            Files.createDirectories(data);
            try (var channel = FileChannel.open(data.resolve("accounts.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var lock = channel.tryLock()) {
                if (lock == null) throw new IOException("Папка данных уже используется другим экземпляром.");
                var codec = new CsvWalletCodec();
                var service = new FinanceService(new FileAccountStore(data.resolve("accounts.db")), codec, new Pbkdf2Passwords());
                var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                Console console = System.console();
                PrintStream output = console == null ? new PrintStream(System.out, true, StandardCharsets.UTF_8) : System.out;
                new FinanceCli(service, codec, input, output, console).run();
            }
        } catch (IOException | InvalidPathException | OverlappingFileLockException error) {
            System.err.println("Ошибка приложения: " + error.getMessage());
            System.exit(1);
        }
    }
}
