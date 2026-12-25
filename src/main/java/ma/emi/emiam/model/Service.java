package ma.emi.emiam.model;

import java.time.LocalTime;

public enum Service {
    PETIT_DEJEUNER("Petit-déjeuner", LocalTime.of(7, 30)),
    DEJEUNER("Déjeuner", LocalTime.of(12, 30)),
    DINER("Dîner", LocalTime.of(19, 30));
    public final String label;
    public final LocalTime debutParDefaut;
    Service(String label, LocalTime debut) { this.label = label; this.debutParDefaut = debut; }
}
