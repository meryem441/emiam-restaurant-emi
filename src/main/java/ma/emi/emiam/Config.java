package ma.emi.emiam;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** Configuration technique (port, base de données). Priorité : variable d'environnement EMIAM_*, propriété -Demiam.*, fichier config/emiam.properties. */
public final class Config {
    private static final Properties P = new Properties();

    static {
        Path f = Paths.get(System.getProperty("emiam.config", "config/emiam.properties"));
        if (Files.exists(f)) {
            try (InputStream in = Files.newInputStream(f)) {
                P.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private Config() {}

    public static String get(String key, String def) {
        String env = System.getenv("EMIAM_" + key.toUpperCase().replace('.', '_'));
        if (env != null && !env.isEmpty()) return env;
        String sys = System.getProperty("emiam." + key);
        if (sys != null) return sys;
        return P.getProperty(key, def).trim();
    }

    public static int getInt(String key, int def) {
        return Integer.parseInt(get(key, String.valueOf(def)));
    }

    public static boolean getBool(String key, boolean def) {
        return Boolean.parseBoolean(get(key, String.valueOf(def)));
    }
}
