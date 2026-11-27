package finance.core;

import java.io.IOException;
import java.util.Map;

public interface AccountStore {
    record Snapshot(String passwordHash, String wallet) {}
    Map<String, Snapshot> load() throws IOException;
    void save(Map<String, Snapshot> accounts) throws IOException;
}
