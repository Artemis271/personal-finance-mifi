package finance.core;

public interface PasswordCodec {
    String hash(String password);
    boolean matches(String password, String hash);
}
