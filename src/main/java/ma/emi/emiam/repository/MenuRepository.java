package ma.emi.emiam.repository;

import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.Service;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class MenuRepository {
    private MenuRepository() {}

    private static final java.time.format.DateTimeFormatter HHMM = java.time.format.DateTimeFormatter.ofPattern("HH:mm");

    private static final String SELECT = "SELECT m.id, m.date_menu, m.service, m.description, m.prix, m.places, m.heure_debut, "
        + "m.delai_reservation_h, m.delai_annulation_h, m.etat, "
        + "(SELECT COUNT(*) FROM reservations r WHERE r.menu_id = m.id AND r.statut = 'CONFIRMEE') AS reservees FROM menus m ";

    static Menu map(ResultSet r) throws SQLException {
        return new Menu(r.getLong(1), r.getObject(2, LocalDate.class), Service.valueOf(r.getString(3)), r.getString(4),
            r.getBigDecimal(5), r.getInt(6), LocalTime.parse(r.getString(7)), r.getObject(8, Integer.class),
            r.getObject(9, Integer.class), "PUBLIE".equals(r.getString(10)), r.getInt(11));
    }

    public static Menu parId(Connection c, long id) throws SQLException {
        return Sql.one(c, SELECT + "WHERE m.id = ?", MenuRepository::map, id);
    }

    /** Verrouille le menu : deux étudiants ne peuvent pas prendre la dernière place en même temps (F12). */
    public static Menu verrouiller(Connection c, long id) throws SQLException {
        Sql.one(c, "SELECT id FROM menus WHERE id = ? FOR UPDATE", r -> r.getLong(1), id);
        return parId(c, id);
    }

    public static Menu parDateService(Connection c, LocalDate d, Service s) throws SQLException {
        return Sql.one(c, SELECT + "WHERE m.date_menu = ? AND m.service = ?", MenuRepository::map, d, s.name());
    }

    public static List<Menu> entre(Connection c, LocalDate du, LocalDate au, boolean publiesSeulement) throws SQLException {
        return Sql.list(c, SELECT + "WHERE m.date_menu >= ? AND m.date_menu <= ? " + (publiesSeulement ? "AND m.etat = 'PUBLIE' " : "")
            + "ORDER BY m.date_menu, m.heure_debut", MenuRepository::map, du, au);
    }

    public static List<Menu> depuis(Connection c, LocalDate du) throws SQLException {
        return Sql.list(c, SELECT + "WHERE m.date_menu >= ? ORDER BY m.date_menu, m.heure_debut", MenuRepository::map, du);
    }

    public static long inserer(Connection c, LocalDate date, Service s, String description, BigDecimal prix, int places,
                               LocalTime heure, Integer delaiRes, Integer delaiAnn) throws SQLException {
        return Sql.insert(c, "INSERT INTO menus (date_menu, service, description, prix, places, heure_debut, delai_reservation_h, "
            + "delai_annulation_h, etat) VALUES (?,?,?,?,?,?,?,?,'BROUILLON')", date, s.name(), description, prix, places,
            heure.format(HHMM), delaiRes, delaiAnn);
    }

    public static void modifier(Connection c, long id, String description, BigDecimal prix, int places, LocalTime heure,
                                Integer delaiRes, Integer delaiAnn) throws SQLException {
        Sql.exec(c, "UPDATE menus SET description = ?, prix = ?, places = ?, heure_debut = ?, delai_reservation_h = ?, "
            + "delai_annulation_h = ? WHERE id = ?", description, prix, places, heure.format(HHMM), delaiRes, delaiAnn, id);
    }

    public static void majEtat(Connection c, long id, boolean publie) throws SQLException {
        Sql.exec(c, "UPDATE menus SET etat = ? WHERE id = ?", publie ? "PUBLIE" : "BROUILLON", id);
    }

    public static void supprimer(Connection c, long id) throws SQLException {
        Sql.exec(c, "DELETE FROM reservations WHERE menu_id = ? AND statut = 'ANNULEE'", id);
        Sql.exec(c, "DELETE FROM menus WHERE id = ?", id);
    }
}
