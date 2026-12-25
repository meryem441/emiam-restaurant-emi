package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.TypeOp;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;

/** F25 : le régisseur ajoute ou retire de l'argent (par exemple une recharge en espèces), avec un motif obligatoire. */
public final class AdjustmentService {
    private AdjustmentService() {}

    public static BigDecimal valider(String montantSaisi, String motif) {
        BigDecimal m = Fmt.parseMontant(montantSaisi);
        if (m == null || m.signum() <= 0) throw new BusinessException("Le montant doit être un nombre supérieur à 0 (2 décimales au plus)");
        if (motif == null || motif.isBlank()) throw new BusinessException("Le motif est obligatoire");
        if (motif.trim().length() > 150) throw new BusinessException("Le motif est trop long (150 caractères au maximum)");
        return m;
    }

    /** Contrôle avant la page de confirmation : retrait plus grand que le solde, ou solde maximum dépassé. */
    public static void verifier(Utilisateur etudiant, boolean ajout, BigDecimal montant) {
        if (!ajout && etudiant.solde().compareTo(montant) < 0)
            throw new BusinessException("Retrait impossible : il dépasse le solde de l'étudiant (" + Fmt.dh(etudiant.solde()) + ")");
        if (ajout && etudiant.solde().add(montant).compareTo(Params.dec("solde_max")) > 0)
            throw new BusinessException("Le solde ne peut pas dépasser " + Fmt.nombre(Params.dec("solde_max")) + " DH");
    }

    public static void ajuster(Utilisateur regisseur, long etudiantId, boolean ajout, String montantSaisi, String motif) {
        BigDecimal m = valider(montantSaisi, motif);
        BigDecimal delta = ajout ? m : m.negate();
        Ledger.Resultat[] res = new Ledger.Resultat[1];
        Utilisateur[] etu = new Utilisateur[1];
        Database.get().tx(c -> {
            Utilisateur e = UserRepository.verrouiller(c, etudiantId);
            if (e == null || e.role() != Role.ETUDIANT) throw new BusinessException("Étudiant introuvable");
            if (!ajout && e.solde().compareTo(m) < 0)
                throw new BusinessException("Retrait impossible : il dépasse le solde de l'étudiant (" + Fmt.dh(e.solde()) + ")");
            res[0] = Ledger.appliquer(c, etudiantId, delta, TypeOp.AJUSTEMENT,
                "Ajustement par " + regisseur.nomComplet() + " : " + motif.trim(), regisseur.nomComplet(), null, null, true);
            etu[0] = UserRepository.parId(c, etudiantId);
            return null;
        });
        Journal.log(regisseur.nomComplet(), "AJUSTEMENT", Fmt.signe(delta) + " pour " + etu[0].identifiant() + " — " + motif.trim());
        if (res[0].alerteSoldeBas()) EmailService.alerteSoldeBas(etu[0], res[0].nouveauSolde());
    }
}
