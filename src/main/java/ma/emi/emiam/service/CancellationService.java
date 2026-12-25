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

/** F15 : annulation avant le délai limite, remboursement total et statut « annulée » en une seule transaction ; pas de réactivation. */
public final class CancellationService {
    private CancellationService() {}

    public static ResaLigne annuler(long userId, long reservationId) {
        Ledger.Resultat[] res = new Ledger.Resultat[1];
        ResaLigne[] resa = new ResaLigne[1];
        Utilisateur[] user = new Utilisateur[1];
        Database.get().tx(c -> {
            ResaLigne r0 = ReservationRepository.parId(c, reservationId);
            if (r0 == null || r0.userId() != userId) throw new AccesRefuseException();    // C4 : on ne touche qu'à ses propres réservations
            Menu m = MenuRepository.verrouiller(c, r0.menuId());                           // même ordre de verrous que la réservation
            ReservationRepository.verrouiller(c, reservationId);
            ResaLigne r = ReservationRepository.parId(c, reservationId);
            if (!r.confirmee()) throw new BusinessException("Cette réservation est déjà annulée");
            if (r.entreeValidee()) throw new BusinessException("Cette réservation a déjà été utilisée (entrée validée) : elle ne peut plus être annulée");
            if (Maroc.now().isAfter(MenuService.limiteAnnulation(m)))
                throw new BusinessException("Annulation impossible : le délai limite est dépassé");
            Utilisateur u = UserRepository.parId(c, userId);
            ReservationRepository.annuler(c, reservationId, Maroc.now());
            res[0] = Ledger.appliquer(c, userId, r.prix(), TypeOp.REMBOURSEMENT,
                "Remboursement : " + r.service().label + " du " + Fmt.date(r.date()), u.nomComplet(), null, reservationId, false);
            Faults.point(Faults.panneApresRemboursement, "après le remboursement");
            resa[0] = ReservationRepository.parId(c, reservationId);
            user[0] = UserRepository.parId(c, userId);
            return null;
        });
        Journal.log(user[0].nomComplet(), "ANNULATION", resa[0].numero());
        EmailService.operationReservation(user[0], resa[0], "Annulation", res[0].nouveauSolde());
        return resa[0];
    }
}
