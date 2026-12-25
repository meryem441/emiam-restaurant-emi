package ma.emi.emiam.repository;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/** Journal d'actions (NF12), emails capturés (outil de test, F23) et jetons à usage unique (confirmation, réinitialisation). */
public final class MiscRepository {
    private MiscRepository() {}

    public record Entree(LocalDateTime date, String auteur, String evenement, String details) {}
    public record Mail(long id, LocalDateTime date, String destinataire, String sujet, String corps) {}

    public static void journal(Connection c, LocalDateTime now, String auteur, String evenement, String details) throws SQLException {
        String d = details == null ? null : (details.length() > 390 ? details.substring(0, 390) : details);
        Sql.exec(c, "INSERT INTO journal (date_heure, auteur, evenement, details) VALUES (?,?,?,?)", now, auteur, evenement, d);
    }

    public static List<Entree> journalRecent(Connection c, int n) throws SQLException {
        return Sql.list(c, "SELECT date_heure, auteur, evenement, details FROM journal ORDER BY id DESC LIMIT ?",
            r -> new Entree(Sql.dt(r, "date_heure"), r.getString(2), r.getString(3), r.getString(4)), n);
    }

    public static void mail(Connection c, LocalDateTime now, String dest, String sujet, String corps) throws SQLException {
        Sql.exec(c, "INSERT INTO emails (date_heure, destinataire, sujet, corps) VALUES (?,?,?,?)", now, dest, sujet, corps);
    }

    public static List<Mail> mails(Connection c, int n) throws SQLException {
        return Sql.list(c, "SELECT id, date_heure, destinataire, sujet, corps FROM emails ORDER BY id DESC LIMIT ?",
            r -> new Mail(r.getLong(1), Sql.dt(r, "date_heure"), r.getString(3), r.getString(4), r.getString(5)), n);
    }

    public static int nombreMails(Connection c, String destinataire) throws SQLException {
        return Sql.one(c, "SELECT COUNT(*) FROM emails WHERE destinataire = ?", r -> r.getInt(1), destinataire);
    }

    public static void jeton(Connection c, long userId, String type, String hash, LocalDateTime expire) throws SQLException {
        Sql.exec(c, "INSERT INTO jetons (user_id, type_jeton, hash, expire_le, utilise) VALUES (?,?,?,?,FALSE)", userId, type, hash, expire);
    }

    /** Consomme un jeton valide (non utilisé, non expiré) : retourne l'identifiant de l'utilisateur, ou null. Usage unique garanti. */
    public static Long consommerJeton(Connection c, String type, String hash, LocalDateTime now) throws SQLException {
        record J(long id, long userId) {}
        J j = Sql.one(c, "SELECT id, user_id FROM jetons WHERE hash = ? AND type_jeton = ? AND utilise = FALSE AND expire_le > ?",
            r -> new J(r.getLong(1), r.getLong(2)), hash, type, now);
        if (j == null) return null;
        int n = Sql.exec(c, "UPDATE jetons SET utilise = TRUE WHERE id = ? AND utilise = FALSE", j.id());
        return n == 1 ? j.userId() : null;
    }

    public static boolean jetonValide(Connection c, String type, String hash, LocalDateTime now) throws SQLException {
        return Sql.one(c, "SELECT id FROM jetons WHERE hash = ? AND type_jeton = ? AND utilise = FALSE AND expire_le > ?",
            r -> r.getLong(1), hash, type, now) != null;
    }
}
