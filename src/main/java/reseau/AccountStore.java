package reseau;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Properties;

/** Persistent, server-side salted password hashes. */
final class AccountStore {
    private final Path file = Path.of(System.getProperty("whatsapp.accounts", "data/accounts.properties")).toAbsolutePath();
    private final Properties accounts = new Properties();
    private final SecureRandom random = new SecureRandom();

    AccountStore() {
        if (Files.exists(file)) {
            try (var input = Files.newInputStream(file)) { accounts.load(input); }
            catch (IOException e) { throw new IllegalStateException("Cannot read accounts.", e); }
        }
    }

    synchronized void register(String username, String password) {
        if (!username.matches("[A-Za-z0-9_.-]{3,64}"))
            throw new IllegalArgumentException("Use 3–64 letters, numbers, dots, dashes or underscores.");
        if (password == null || password.length() < 8 || password.length() > 128)
            throw new IllegalArgumentException("Password must be 8–128 characters.");
        if (accounts.containsKey(username)) throw new IllegalArgumentException("Username already registered.");
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        accounts.setProperty(username, Base64.getEncoder().encodeToString(salt) + ":"
                + Base64.getEncoder().encodeToString(hash(password, salt)));
        Path temp = null;
        try {
            Files.createDirectories(file.getParent());
            temp = Files.createTempFile(file.getParent(), "accounts-", ".tmp");
            try (var output = Files.newOutputStream(temp)) { accounts.store(output, "Account hashes"); }
            try { Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException e) {
            accounts.remove(username);
            throw new IllegalStateException("Could not save account.", e);
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
        }
    }

    synchronized boolean verify(String username, String password) {
        String stored = accounts.getProperty(username);
        if (stored == null || password == null || password.length() > 128) return false;
        try {
            String[] parts = stored.split(":", -1);
            return MessageDigest.isEqual(Base64.getDecoder().decode(parts[1]),
                    hash(password, Base64.getDecoder().decode(parts[0])));
        } catch (RuntimeException e) { return false; }
    }

    private static byte[] hash(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 600_000, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch (Exception e) { throw new IllegalStateException("Password hashing unavailable.", e); }
        finally { spec.clearPassword(); }
    }
}
