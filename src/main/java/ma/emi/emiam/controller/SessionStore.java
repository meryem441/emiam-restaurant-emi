package ma.emi.emiam.controller;

import ma.emi.emiam.Maroc;
import ma.emi.emiam.service.Params;
import ma.emi.emiam.service.PasswordHasher;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Sessions en mémoire : expiration après inactivité (F02), nouvel identifiant à la connexion, fermeture de toutes les sessions d'un compte. */
public final class SessionStore {
    private SessionStore() {}

    private static final Map<String, Session> SESSIONS = new ConcurrentHashMap<>();

    public static Session creer() {
        Session s = new Session(PasswordHasher.jetonAleatoire(), PasswordHasher.jetonAleatoire(), Maroc.now());
        SESSIONS.put(s.id, s);
        return s;
    }

    /** Retourne la session si elle existe et n'a pas expiré ; une session expirée est supprimée. */
    public static Session trouver(String id, boolean[] expiree) {
        if (id == null) return null;
        Session s = SESSIONS.get(id);
        if (s == null) return null;
        LocalDateTime now = Maroc.now();
        if (s.derniere.plusMinutes(Params.integer("inactivite_minutes")).isBefore(now)) {
            SESSIONS.remove(id);
            expiree[0] = s.userId != null;
            return null;
        }
        s.derniere = now;
        return s;
    }

    /** Connexion : on crée une nouvelle session (jamais de réutilisation de l'ancienne). */
    public static Session ouvrir(Session ancienne, long userId) {
        if (ancienne != null) SESSIONS.remove(ancienne.id);
        Session s = creer();
        s.userId = userId;
        return s;
    }

    public static void supprimer(Session s) { if (s != null) SESSIONS.remove(s.id); }

    public static void fermerSessionsDe(long userId) {
        SESSIONS.values().removeIf(s -> s.userId != null && s.userId == userId);
    }

    public static void purgerExpirees() {
        LocalDateTime now = Maroc.now();
        int min = Params.integer("inactivite_minutes");
        SESSIONS.values().removeIf(s -> s.derniere.plusMinutes(min).isBefore(now));
    }
}
