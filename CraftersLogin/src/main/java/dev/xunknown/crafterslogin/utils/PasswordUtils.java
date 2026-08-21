package dev.xunknown.crafterslogin.utils;

import at.favre.lib.crypto.bcrypt.BCrypt;
import java.util.concurrent.ForkJoinPool;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.CompletableFuture;

public class PasswordUtils {
    private static final int DEFAULT_BCRYPT_ROUNDS = 10;

    public static String hashPassword(String password, String algorithm, int bcryptRounds) {
        // Enforce BCrypt for all new passwords to drop plain SHA-256 creation
        return BCrypt.withDefaults().hashToString(bcryptRounds > 0 ? bcryptRounds : DEFAULT_BCRYPT_ROUNDS, password.toCharArray());
    }

    public static CompletableFuture<String> hashPasswordAsync(String password, String algorithm, int bcryptRounds) {
        return CompletableFuture.supplyAsync(() -> hashPassword(password, algorithm, bcryptRounds), ForkJoinPool.commonPool());
    }

    public static boolean verifyPassword(String password, String hash) {
        if (hash == null || hash.isEmpty()) return false;
        // BCrypt hashes
        if (hash.startsWith("$2a$") || hash.startsWith("$2b$") || hash.startsWith("$2y$")) {
            return BCrypt.verifyer().verify(password.toCharArray(), hash).verified;
        }
        // SHA-256 hashes (64-char lowercase hex — legacy support)
        if (hash.length() == 64 && hash.matches("[0-9a-f]+")) {
            return hashSha256(password).equals(hash);
        }
        return false;
    }

    public static CompletableFuture<Boolean> verifyPasswordAsync(String password, String hash) {
        return CompletableFuture.supplyAsync(() -> verifyPassword(password, hash), ForkJoinPool.commonPool());
    }

    private static String hashSha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    public static String hashSHA1(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString().toUpperCase(); // HIBP expects uppercase
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    public static boolean isValidPassword(String password, int minLength, int maxLength, String regex) {
        if (password == null) return false;
        if (password.length() < minLength) return false;
        if (password.length() > maxLength) return false;
        if (regex != null && !regex.isEmpty() && !password.matches(regex)) return false;
        return true;
    }
}
