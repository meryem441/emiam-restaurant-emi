package ma.emi.emiam.service;

import ma.emi.emiam.Maroc;
import ma.emi.emiam.repository.Database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Statement;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Tâches de fond : expiration des recharges en attente (F05) et sauvegarde quotidienne de la base (NF15, automatique avec H2). */
public final class Maintenance {
    private Maintenance() {}

    private static ScheduledExecutorService planificateur;

    public static synchronized void demarrer() {
        if (planificateur != null) return;
        planificateur = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "emiam-maintenance");
            t.setDaemon(true);
            return t;
        });
        planificateur.scheduleWithFixedDelay(() -> {
            try { RechargeService.expirerRechargesEnAttente(); } catch (RuntimeException e) { System.err.println("Expiration : " + e.getMessage()); }
        }, 30, 60, TimeUnit.SECONDS);
        planificateur.scheduleWithFixedDelay(() -> {
            try { sauvegarder(); } catch (RuntimeException e) { System.err.println("Sauvegarde : " + e.getMessage()); }
        }, 1, 24 * 60, TimeUnit.MINUTES);
    }

    public static synchronized void arreter() {
        if (planificateur != null) planificateur.shutdownNow();
        planificateur = null;
    }

    /** Sauvegarde complète en script SQL (restaurable avec RUNSCRIPT). Disponible avec H2 ; pour MySQL/PostgreSQL utiliser mysqldump / pg_dump. */
    public static String sauvegarder() {
        Database db = Database.get();
        if (db.dialect != Database.Dialect.H2) throw new BusinessException("Sauvegarde automatique disponible avec H2 ; avec MySQL/PostgreSQL utilisez mysqldump ou pg_dump (voir README)");
        try {
            Path dir = Paths.get("backups");
            Files.createDirectories(dir);
            String nom = "emiam-" + Maroc.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".sql";
            Path f = dir.resolve(nom);
            db.tx(c -> {
                try (Statement st = c.createStatement()) {
                    st.execute("SCRIPT TO '" + f.toString().replace("'", "''") + "'");
                }
                return null;
            });
            try (Stream<Path> s = Files.list(dir)) {   // on garde les 14 dernières sauvegardes
                s.filter(p -> p.getFileName().toString().startsWith("emiam-")).sorted(java.util.Comparator.reverseOrder()).skip(14).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) { }
                });
            }
            Journal.log("système", "SAUVEGARDE", f.toString());
            return f.toString();
        } catch (IOException e) {
            throw new BusinessException("Sauvegarde impossible : " + e.getMessage());
        }
    }
}
