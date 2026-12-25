package ma.emi.emiam.service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** Mots de passe hachés avec PBKDF2 (HMAC-SHA256) et un sel aléatoire par utilisateur : jamais stockés en clair. */
public final class PasswordHasher {
    private PasswordHasher() {}

    public static volatile int iterations = 120_000;
    private static final SecureRandom RNG = new SecureRandom();

    public record Hache(String hash, String sel) {}

    public static Hache hacher(String mdp) {
        byte[] sel = new byte[16];
        RNG.nextBytes(sel);
        int it = iterations;
        return new Hache("pbkdf2$" + it + "$" + Base64.getEncoder().encodeToString(pbkdf2(mdp, sel, it)),
            Base64.getEncoder().encodeToString(sel));
    }

    public static boolean verifier(String mdp, String hash, String sel) {
        try {
            String[] p = hash.split("\\$");
            byte[] attendu = Base64.getDecoder().decode(p[2]);
            byte[] calcule = pbkdf2(mdp, Base64.getDecoder().decode(sel), Integer.parseInt(p[1]));
            return MessageDigest.isEqual(attendu, calcule);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static byte[] pbkdf2(String mdp, byte[] sel, int it) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(mdp.toCharArray(), sel, it, 256)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String jetonAleatoire() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    public static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
