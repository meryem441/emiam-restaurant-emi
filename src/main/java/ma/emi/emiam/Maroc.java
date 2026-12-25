package ma.emi.emiam;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** RG5 : toutes les dates et heures sont à l'heure locale du Maroc. */
public final class Maroc {
    public static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private static volatile long decalageSecondes = 0;

    private Maroc() {}

    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE).plusSeconds(decalageSecondes).truncatedTo(ChronoUnit.SECONDS);
    }

    public static LocalDate today() {
        return now().toLocalDate();
    }

    /** Réservé aux tests : avance (ou recule) l'horloge de l'application. */
    public static void decaler(long secondes) {
        decalageSecondes = secondes;
    }
}
