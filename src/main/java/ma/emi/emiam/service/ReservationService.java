package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.TypeOp;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MenuRepository;
import ma.emi.emiam.repository.ReservationRepository;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/** F12 réservation (débit + création en une seule transaction, RG4), F13 solde insuffisant, F14 liste des réservations. */
public final class ReservationService {
    private ReservationService() {}

    public record Recap(Menu menu, BigDecimal solde, BigDecimal soldeApres, BigDecimal manque) {}

    public record Confirmation(ResaLigne reservation, BigDecimal nouveauSolde) {}

    /** Vérifications dans l'ordre du cahier des charges : menu publié, délai, service pas déjà réservé, place restante. */
    private static void verifierMenu(Connection c, Menu m, long userId) throws SQLException {
        if (m == null || !m.publie()) throw new BusinessException("Ce menu n'est pas disponible à la réservation");
        if (Maroc.now().isAfter(MenuService.limiteReservation(m)))
            throw new BusinessException("Les réservations sont fermées pour ce service (délai dépassé)");
        if (ReservationRepository.dejaReserve(c, userId, m.id())) throw new BusinessException("Vous avez déjà réservé ce service à cette date");
        if (m.restantes() <= 0) throw new BusinessException("Il n'y a plus de place pour ce service");
    }

    /** Récapitulatif avant confirmation. Si le solde est insuffisant, « manque » est positif (F13). */
    public static Recap recapitulatif(long userId, long menuId) {
        return Database.get().tx(c -> {
            Menu m = MenuRepository.parId(c, menuId);
            verifierMenu(c, m, userId);
            BigDecimal solde = UserRepository.parId(c, userId).solde();
            BigDecimal manque = m.prix().subtract(solde);
            return new Recap(m, solde, solde.subtract(m.prix()), manque.signum() > 0 ? manque : BigDecimal.ZERO);
        });
    }

    public static Confirmation reserver(long userId, long menuId) {
        Ledger.Resultat[] res = new Ledger.Resultat[1];
        ResaLigne[] resa = new ResaLigne[1];
        Utilisateur[] user = new Utilisateur[1];
        Database.get().tx(c -> {
            Menu m = MenuRepository.verrouiller(c, menuId);          // verrou : la dernière place ne peut être prise que par un étudiant
            verifierMenu(c, m, userId);
            Utilisateur u = UserRepository.verrouiller(c, userId);
            if (u.solde().compareTo(m.prix()) < 0) throw new SoldeInsuffisantException(m.prix().subtract(u.solde()));
            long id = ReservationRepository.inserer(c, menuId, userId, m.prix(), Maroc.now());   // le prix payé est celui affiché maintenant (RG3)
            Faults.point(Faults.panneApresDebit, "après la création de la réservation");
            res[0] = Ledger.appliquer(c, userId, m.prix().negate(), TypeOp.REPAS,
                "Repas réservé : " + m.service().label + " du " + Fmt.date(m.date()), u.nomComplet(), null, id, false);
            resa[0] = ReservationRepository.parId(c, id);
            user[0] = UserRepository.parId(c, userId);
            return null;
        });
        Journal.log(user[0].nomComplet(), "RESERVATION", resa[0].numero() + " " + resa[0].service().label + " " + Fmt.date(resa[0].date()));
        EmailService.operationReservation(user[0], resa[0], "Réservation", res[0].nouveauSolde());
        if (res[0].alerteSoldeBas()) EmailService.alerteSoldeBas(user[0], res[0].nouveauSolde());
        return new Confirmation(resa[0], res[0].nouveauSolde());
    }

    public static List<ResaLigne> mesReservations(long userId) {
        return Database.get().tx(c -> ReservationRepository.deUtilisateur(c, userId));
    }

    public static boolean annulable(ResaLigne r, LocalDateTime now) {
        return r.confirmee() && !r.entreeValidee() && !now.isAfter(MenuService.limiteAnnulation(r));
    }
}
