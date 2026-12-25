package ma.emi.emiam.repository;

import ma.emi.emiam.model.LigneHistorique;
import ma.emi.emiam.model.Operation;
import ma.emi.emiam.model.Recharge;
import ma.emi.emiam.model.StatutRecharge;
import ma.emi.emiam.model.TypeOp;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Opérations du solde (transactions.csv du planning) et recharges. Les opérations ne sont jamais modifiées ni supprimées (RG2). */
public final class TransactionRepository {
    private TransactionRepository() {}

    private static final String OP_COLS = "id, user_id, date_heure, type_op, description, montant, solde_avant, solde_apres, auteur, recharge_id, reservation_id";

    static Operation mapOp(ResultSet r) throws SQLException {
        return new Operation(r.getLong(1), r.getLong(2), Sql.dt(r, "date_heure"), TypeOp.valueOf(r.getString(4)), r.getString(5),
            r.getBigDecimal(6), r.getBigDecimal(7), r.getBigDecimal(8), r.getString(9), r.getObject(10, Long.class), r.getObject(11, Long.class));
    }

    static Recharge mapRecharge(ResultSet r) throws SQLException {
        return new Recharge(r.getLong(1), r.getLong(2), r.getBigDecimal(3), StatutRecharge.valueOf(r.getString(4)),
            Sql.dt(r, "cree_le"), r.getString(6));
    }

    private static final String RECH_COLS = "id, user_id, montant, statut, jeton, detail, cree_le";

    public static Operation inserer(Connection c, long userId, LocalDateTime date, TypeOp type, String desc, BigDecimal montant,
                                    BigDecimal avant, BigDecimal apres, String auteur, Long rechargeId, Long reservationId) throws SQLException {
        long id = Sql.insert(c, "INSERT INTO operations (user_id, date_heure, type_op, description, montant, solde_avant, solde_apres, "
            + "auteur, recharge_id, reservation_id) VALUES (?,?,?,?,?,?,?,?,?,?)", userId, date, type.name(), desc, montant, avant,
            apres, auteur, rechargeId, reservationId);
        return new Operation(id, userId, date, type, desc, montant, avant, apres, auteur, rechargeId, reservationId);
    }

    public static List<Operation> operationsDe(Connection c, long userId) throws SQLException {
        return Sql.list(c, "SELECT " + OP_COLS + " FROM operations WHERE user_id = ? ORDER BY date_heure DESC, id DESC",
            TransactionRepository::mapOp, userId);
    }

    public static Operation operationDeRecharge(Connection c, long rechargeId) throws SQLException {
        return Sql.one(c, "SELECT " + OP_COLS + " FROM operations WHERE recharge_id = ?", TransactionRepository::mapOp, rechargeId);
    }

    public static BigDecimal sommeOperations(Connection c, long userId) throws SQLException {
        return Sql.one(c, "SELECT COALESCE(SUM(montant), 0) FROM operations WHERE user_id = ?", r -> r.getBigDecimal(1), userId);
    }

    /** Historique complet : opérations du solde + recharges non réussies (en attente, échouées, annulées). */
    public static List<LigneHistorique> historique(Connection c, long userId) throws SQLException {
        List<LigneHistorique> out = new ArrayList<>();
        for (Operation o : operationsDe(c, userId)) {
            out.add(new LigneHistorique(o.dateHeure(), o.type().label, o.type().name(), o.description(), o.montant(), o.soldeApres(),
                "Réussie", o.type() == TypeOp.RECHARGE ? o.rechargeId() : null));
        }
        for (Recharge r : Sql.list(c, "SELECT " + RECH_COLS + " FROM recharges WHERE user_id = ? AND statut <> 'REUSSIE'",
            TransactionRepository::mapRecharge, userId)) {
            out.add(new LigneHistorique(r.creeLe(), TypeOp.RECHARGE.label, TypeOp.RECHARGE.name(),
                "Recharge par carte" + (r.detail() == null ? "" : " (" + r.detail() + ")"), r.montant(), null, r.statut().label, null));
        }
        out.sort(Comparator.comparing(LigneHistorique::date).reversed());
        return out;
    }

    // ---- recharges ----
    public static long insererRecharge(Connection c, long userId, BigDecimal montant, String jeton, LocalDateTime now) throws SQLException {
        return Sql.insert(c, "INSERT INTO recharges (user_id, montant, statut, jeton, cree_le, mis_a_jour_le) VALUES (?,?,'EN_ATTENTE',?,?,?)",
            userId, montant, jeton, now, now);
    }

    public static Recharge rechargeParId(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT " + RECH_COLS + " FROM recharges WHERE id = ?", TransactionRepository::mapRecharge, id);
    }

    public static Recharge verrouillerRecharge(Connection c, long id) throws SQLException {
        return Sql.one(c, "SELECT " + RECH_COLS + " FROM recharges WHERE id = ? FOR UPDATE", TransactionRepository::mapRecharge, id);
    }

    public static void majStatutRecharge(Connection c, long id, StatutRecharge s, String detail, LocalDateTime now) throws SQLException {
        Sql.exec(c, "UPDATE recharges SET statut = ?, detail = ?, mis_a_jour_le = ? WHERE id = ?", s.name(), detail, now, id);
    }

    public static int expirerEnAttente(Connection c, LocalDateTime limite, LocalDateTime now) throws SQLException {
        return Sql.exec(c, "UPDATE recharges SET statut = 'ECHOUEE', detail = 'expirée', mis_a_jour_le = ? WHERE statut = 'EN_ATTENTE' AND cree_le < ?",
            now, limite);
    }

    public record RechargeLigne(long id, LocalDateTime date, String nom, String prenom, String identifiant, BigDecimal montant, String statut) {}

    public static List<RechargeLigne> rechargesPeriode(Connection c, LocalDateTime du, LocalDateTime auExclu) throws SQLException {
        return Sql.list(c, "SELECT r.id, r.cree_le, u.nom, u.prenom, u.identifiant, r.montant, r.statut FROM recharges r JOIN utilisateurs u ON u.id = r.user_id "
            + "WHERE r.cree_le >= ? AND r.cree_le < ? ORDER BY r.cree_le, r.id",
            rs -> new RechargeLigne(rs.getLong(1), Sql.dt(rs, "cree_le"), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6),
                StatutRecharge.valueOf(rs.getString(7)).label), du, auExclu);
    }

    public record Bilan(int nombre, BigDecimal montant) {}

    /** Recharges réussies d'une journée (tableau de bord F16). */
    public static Bilan rechargesReussies(Connection c, LocalDateTime du, LocalDateTime auExclu) throws SQLException {
        return Sql.one(c, "SELECT COUNT(*), COALESCE(SUM(montant), 0) FROM operations WHERE type_op = 'RECHARGE' AND date_heure >= ? AND date_heure < ?",
            r -> new Bilan(r.getInt(1), r.getBigDecimal(2)), du, auExclu);
    }

    public record Ecart(long userId, String identifiant, BigDecimal solde, BigDecimal somme) {}

    /** NF14 : le solde de chaque compte doit être égal au total de ses opérations. */
    public static List<Ecart> ecartsDeSolde(Connection c) throws SQLException {
        return Sql.list(c, "SELECT u.id, u.identifiant, u.solde, COALESCE((SELECT SUM(o.montant) FROM operations o WHERE o.user_id = u.id), 0) "
            + "FROM utilisateurs u", r -> new Ecart(r.getLong(1), r.getString(2), r.getBigDecimal(3), r.getBigDecimal(4))).stream()
            .filter(e -> e.solde().compareTo(e.somme()) != 0).toList();
    }
}
