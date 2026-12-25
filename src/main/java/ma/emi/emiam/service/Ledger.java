package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Operation;
import ma.emi.emiam.model.TypeOp;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Sql;
import ma.emi.emiam.repository.TransactionRepository;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Seul endroit où le solde change. Chaque changement est enregistré comme une opération qui ne peut ni être modifiée
 * ni supprimée (RG2), le solde ne peut jamais être négatif (RG1). À appeler dans une transaction (RG4).
 */
public final class Ledger {
    private Ledger() {}

    public record Resultat(Operation operation, boolean alerteSoldeBas, BigDecimal nouveauSolde) {}

    public static Resultat appliquer(Connection c, long userId, BigDecimal delta, TypeOp type, String description, String auteur,
                                     Long rechargeId, Long reservationId, boolean verifierPlafond) throws SQLException {
        Utilisateur u = UserRepository.verrouiller(c, userId);
        if (u == null) throw new BusinessException("Compte introuvable");
        BigDecimal d = delta.setScale(2, RoundingMode.HALF_UP);
        BigDecimal avant = u.solde();
        BigDecimal apres = avant.add(d);
        if (apres.signum() < 0) throw new BusinessException("Le solde ne peut pas être négatif");
        if (verifierPlafond && d.signum() > 0 && apres.compareTo(Params.dec("solde_max")) > 0)
            throw new BusinessException("Le solde ne peut pas dépasser " + Fmt.nombre(Params.dec("solde_max")) + " DH");

        boolean bas = apres.compareTo(Params.dec("seuil_alerte")) < 0;
        boolean alerte = false;
        boolean drapeau = u.alerteEnvoyee();
        if (bas && !drapeau) { drapeau = true; alerte = true; }   // F30 : une seule alerte tant que le solde n'est pas repassé au-dessus
        else if (!bas && drapeau) drapeau = false;

        Sql.exec(c, "UPDATE utilisateurs SET solde = ?, alerte_envoyee = ? WHERE id = ?", apres, drapeau, userId);
        Operation op = TransactionRepository.inserer(c, userId, Maroc.now(), type, description, d, avant, apres, auteur, rechargeId, reservationId);
        return new Resultat(op, alerte, apres);
    }
}
