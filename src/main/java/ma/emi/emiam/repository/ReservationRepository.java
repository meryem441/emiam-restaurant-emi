package ma.emi.emiam.repository;

import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Service;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ReservationRepository {
    private ReservationRepository() {}

    private static final String SELECT = "SELECT r.id, r.menu_id, r.user_id, m.date_menu, m.service, m.heure_debut, m.delai_annulation_h, "
        + "u.nom, u.prenom, u.identifiant, r.prix_paye, r.statut, r.code_qr, r.entree_le FROM reservations r "
        + "JOIN menus m ON m.id = r.menu_id JOIN utilisateurs u ON u.id = r.user_id ";

    static ResaLigne map(ResultSet r) throws SQLException {
        return new ResaLigne(r.getLong(1), r.getLong(2), r.getLong(3), r.getObject(4, LocalDate.class),
            Service.valueOf(r.getString(5)), LocalTime.parse(r.getString(6)), r.getObject(7, Integer.class),
            r.getString(8), r.getString(9), r.getString(10), r.getBigDecimal(11), r.getString(12), r.getString(13), Sql.dt(r, "entree_le"));
    }

    public static ResaLigne parId(Connection c, long id) throws SQLException {
        return Sql.one(c, SELECT + "WHERE r.id = ?", ReservationRepository::map, id);
    }

    public static void verrouiller(Connection c, long id) throws SQLException {
        Sql.one(c, "SELECT id FROM reservations WHERE id = ? FOR UPDATE", r -> r.getLong(1), id);
    }

    public static ResaLigne parCode(Connection c, String code) throws SQLException {
        return Sql.one(c, SELECT + "WHERE r.code_qr = ?", ReservationRepository::map, code);
    }

    public static void verrouillerParCode(Connection c, String code) throws SQLException {
        Sql.one(c, "SELECT id FROM reservations WHERE code_qr = ? FOR UPDATE", r -> r.getLong(1), code);
    }

    /** Marque l'entrée une seule fois : retourne 0 si elle était déjà validée. */
    public static int marquerEntree(Connection c, long id, LocalDateTime now, String par) throws SQLException {
        return Sql.exec(c, "UPDATE reservations SET entree_le = ?, entree_par = ? WHERE id = ? AND entree_le IS NULL AND statut = 'CONFIRMEE'", now, par, id);
    }

    public static List<ResaLigne> deUtilisateur(Connection c, long userId) throws SQLException {
        return Sql.list(c, SELECT + "WHERE r.user_id = ? ORDER BY m.date_menu DESC, m.heure_debut DESC, r.id DESC",
            ReservationRepository::map, userId);
    }

    public static List<ResaLigne> confirmeesDuMenu(Connection c, long menuId) throws SQLException {
        return Sql.list(c, SELECT + "WHERE r.menu_id = ? AND r.statut = 'CONFIRMEE' ORDER BY r.id", ReservationRepository::map, menuId);
    }

    public static boolean dejaReserve(Connection c, long userId, long menuId) throws SQLException {
        return Sql.one(c, "SELECT id FROM reservations WHERE user_id = ? AND menu_id = ? AND statut = 'CONFIRMEE'",
            r -> r.getLong(1), userId, menuId) != null;
    }

    public static Set<Long> menusReserves(Connection c, long userId, LocalDate du, LocalDate au) throws SQLException {
        return new HashSet<>(Sql.list(c, "SELECT r.menu_id FROM reservations r JOIN menus m ON m.id = r.menu_id "
            + "WHERE r.user_id = ? AND r.statut = 'CONFIRMEE' AND m.date_menu >= ? AND m.date_menu <= ?",
            r -> r.getLong(1), userId, du, au));
    }

    /** Réservations confirmées d'un jour avec recherche (tableau de bord du régisseur, F16). */
    public static List<ResaLigne> confirmeesDuJour(Connection c, LocalDate jour, String q) throws SQLException {
        String m = "%" + (q == null ? "" : q.trim().toLowerCase()) + "%";
        return Sql.list(c, SELECT + "WHERE m.date_menu = ? AND r.statut = 'CONFIRMEE' AND (LOWER(u.nom) LIKE ? OR LOWER(u.prenom) LIKE ? "
            + "OR LOWER(u.identifiant) LIKE ?) ORDER BY m.heure_debut, u.nom, u.prenom", ReservationRepository::map, jour, m, m, m);
    }

    public static List<ResaLigne> periode(Connection c, LocalDate du, LocalDate au) throws SQLException {
        return Sql.list(c, SELECT + "WHERE m.date_menu >= ? AND m.date_menu <= ? ORDER BY m.date_menu, m.heure_debut, u.nom, r.id",
            ReservationRepository::map, du, au);
    }

    public static long inserer(Connection c, long menuId, long userId, BigDecimal prix, LocalDateTime now) throws SQLException {
        String code = ma.emi.emiam.service.PasswordHasher.jetonAleatoire().substring(0, 32);   // code aléatoire du QR : impossible à deviner
        return Sql.insert(c, "INSERT INTO reservations (menu_id, user_id, prix_paye, statut, cree_le, code_qr) VALUES (?,?,?,'CONFIRMEE',?,?)",
            menuId, userId, prix, now, code);
    }

    public static void annuler(Connection c, long id, LocalDateTime now) throws SQLException {
        Sql.exec(c, "UPDATE reservations SET statut = 'ANNULEE', annule_le = ? WHERE id = ?", now, id);
    }
}
