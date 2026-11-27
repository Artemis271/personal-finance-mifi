package finance.core;

public interface WalletCodec {
    String encode(Wallet wallet);
    Wallet decode(String snapshot);
}
