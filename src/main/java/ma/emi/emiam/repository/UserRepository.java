package ma.emi.emiam.repository;

import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Utilisateur;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/** Lecture et écriture de la table utilisateurs (équivalent de UserRepository du backlog : users.csv devient une vraie table). */
public final class UserRepository {
    private UserRepository() {}

    static final String COLS = "id, nom, prenom, email, identifiant, role_nom, solde, actif, confirme, alertes_email, alerte_envoyee";

    public record Creds(Utilisateur user, String hash, String sel, int echecs, LocalDateTime bloqueJusqua) {}

    static Utilisateur map(ResultSet r) throws SQLException {
        return new Utilisateur(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5),
            Role.valueOf(r.getString(6)), r.getBigDecimal(7), r.getBoolean(8), r.getBoolean(9), r.getBoolean(10),
            r.getBoolean(11));
    }

    public static Utilisateur parId(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT " + COLS + " FROM utilisateurs WHERE id = ?", UserRepository::map, id);
    }

    /** Verrouille la ligne jusqu'à la fin de la transaction : évite deux modifications simultanées du solde. */
    public static Utilisateur verrouiller(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT " + COLS + " FROM utilisateurs WHERE id = ? FOR UPDATE", UserRepository::map, id);
    }

    public static Utilisateur parEmail(Connection c, String email) throws SQLException {
        return Sql.one(c, "SELECT " + COLS + " FROM utilisateurs WHERE email = ?", UserRepository::map, email);
    }

    public static Creds creds(Connection c, String email) throws SQLException {
        return Sql.one(c, "SELECT " + COLS + ", mdp_hash, mdp_sel, echecs, bloque_jusqua FROM utilisateurs WHERE email = ?",
            r -> new Creds(map(r), r.getString(12), r.getString(13), r.getInt(14), Sql.dt(r, "bloque_jusqua")), email);
    }

    public static Creds credsParId(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT " + COLS + ", mdp_hash, mdp_sel, echecs, bloque_jusqua FROM utilisateurs WHERE id = ?",
            r -> new Creds(map(r), r.getString(12), r.getString(13), r.getInt(14), Sql.dt(r, "bloque_jusqua")), id);
    }

    public static boolean emailExiste(Connection c, String email) throws SQLException {
        return Sql.one(c, "SELECT id FROM utilisateurs WHERE email = ?", r -> r.getLong(1), email) != null;
    }

    public static boolean identifiantExiste(Connection c, String identifiant) throws SQLException {
        return Sql.one(c, "SELECT id FROM utilisateurs WHERE identifiant = ?", r -> r.getLong(1), identifiant) != null;
    }

    public static long creer(Connection c, String nom, String prenom, String email, String identifiant, String hash,
                             String sel, Role role, boolean confirme, LocalDateTime now) throws SQLException {
        return Sql.insert(c, "INSERT INTO utilisateurs (nom, prenom, email, identifiant, mdp_hash, mdp_sel, role_nom, solde, "
            + "actif, confirme, echecs, alertes_email, alerte_envoyee, cree_le) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            nom, prenom, email, identifiant, hash, sel, role.name(), BigDecimal.ZERO.setScale(2), true, confirme, 0, true, false, now);
    }

    private static String motif(String q) {
        return "%" + (q == null ? "" : q.trim().toLowerCase()) + "%";
    }

    private static final String FILTRE = " WHERE (LOWER(nom) LIKE ? OR LOWER(prenom) LIKE ? OR LOWER(identifiant) LIKE ? OR LOWER(email) LIKE ?) ";

    public static List<Utilisateur> rechercher(Connection c, String q, Role role, int offset, int limit) throws SQLException {
        String m = motif(q);
        if (role == null)
            return Sql.list(c, "SELECT " + COLS + " FROM utilisateurs" + FILTRE + "ORDER BY nom, prenom, id LIMIT ? OFFSET ?",
                UserRepository::map, m, m, m, m, limit, offset);
        return Sql.list(c, "SELECT " + COLS + " FROM utilisateurs" + FILTRE + "AND role_nom = ? ORDER BY nom, prenom, id LIMIT ? OFFSET ?",
            UserRepository::map, m, m, m, m, role.name(), limit, offset);
    }

    public static int compter(Connection c, String q, Role role) throws SQLException {
        String m = motif(q);
        if (role == null)
            return Sql.one(c, "SELECT COUNT(*) FROM utilisateurs" + FILTRE, r -> r.getInt(1), m, m, m, m);
        return Sql.one(c, "SELECT COUNT(*) FROM utilisateurs" + FILTRE + "AND role_nom = ?", r -> r.getInt(1), m, m, m, m, role.name());
    }

    public static int compterAdminsActifs(Connection c) throws SQLException {
        return Sql.one(c, "SELECT COUNT(*) FROM utilisateurs WHERE role_nom = 'ADMINISTRATEUR' AND actif = TRUE", r -> r.getInt(1));
    }

    public static void majEchecs(Connection c, long id, int echecs, LocalDateTime bloqueJusqua) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET echecs = ?, bloque_jusqua = ? WHERE id = ?", echecs, bloqueJusqua, id);
    }

    public static void majMotDePasse(Connection c, long id, String hash, String sel) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET mdp_hash = ?, mdp_sel = ?, echecs = 0, bloque_jusqua = NULL WHERE id = ?", hash, sel, id);
    }

    public static void confirmer(Connection c, long id) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET confirme = TRUE WHERE id = ?", id);
    }

    public static void majActif(Connection c, long id, boolean actif) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET actif = ? WHERE id = ?", actif, id);
    }

    public static void majRole(Connection c, long id, Role role) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET role_nom = ? WHERE id = ?", role.name(), id);
    }

    public static void majProfil(Connection c, long id, String nom, String prenom, boolean alertes) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET nom = ?, prenom = ?, alertes_email = ? WHERE id = ?", nom, prenom, alertes, id);
    }

    public static void anonymiser(Connection c, long id) throws SQLException {
        Sql.exec(c, "UPDATE utilisateurs SET nom = 'Anonyme', prenom = 'Compte', email = ?, identifiant = ?, actif = FALSE WHERE id = ?",
            "anonyme-" + id + "@supprime.local", "ANON-" + id, id);
    }
}
