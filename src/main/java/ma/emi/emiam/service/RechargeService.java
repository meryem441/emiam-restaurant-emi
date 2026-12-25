package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Operation;
import ma.emi.emiam.model.Recharge;
import ma.emi.emiam.model.StatutRecharge;
import ma.emi.emiam.model.TypeOp;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.DataException;
import ma.emi.emiam.repository.TransactionRepository;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

/** F04 recharge par carte (paiement simulé) et F05 statuts : en attente, réussie, échouée, annulée. */
public final class RechargeService {
    private RechargeService() {}

    public record Resultat(StatutRecharge statut, String message, BigDecimal soldeApres, long rechargeId) {}

    /** Valide le montant : strictement positif, dans les limites, et sans dépasser le solde maximum. */
    public static BigDecimal validerMontant(String saisie, BigDecimal soldeActuel) {
        BigDecimal m = Fmt.parseMontant(saisie);
        if (m == null) throw new BusinessException("Montant invalide : saisissez un nombre (2 décimales au plus)");
        BigDecimal min = Params.dec("recharge_min"), max = Params.dec("recharge_max");
        if (m.signum() <= 0 || m.compareTo(min) < 0 || m.compareTo(max) > 0)
            throw new BusinessException("Le montant doit être compris entre " + Fmt.nombre(min) + " et " + Fmt.nombre(max) + " DH");
        if (soldeActuel.add(m).compareTo(Params.dec("solde_max")) > 0)
            throw new BusinessException("Le solde ne peut pas dépasser " + Fmt.nombre(Params.dec("solde_max")) + " DH");
        return m;
    }

    private static final Pattern EXPIRATION = Pattern.compile("^(0[1-9]|1[0-2])\\s*/\\s*(\\d{2})$");

    static void validerCarte(String numero, String expiration, String cvc) {
        String n = numero == null ? "" : numero.replaceAll("[\\s-]", "");
        if (n.isEmpty() || expiration == null || expiration.isBlank() || cvc == null || cvc.isBlank())
            throw new BusinessException("Renseignez les informations de la carte de test");
        if (!n.matches("\\d{13,19}")) throw new BusinessException("Numéro de carte invalide");
        var m = EXPIRATION.matcher(expiration.trim());
        if (!m.matches()) throw new BusinessException("Date d'expiration invalide (format MM/AA)");
        int mois = Integer.parseInt(m.group(1)), an = 2000 + Integer.parseInt(m.group(2));
        var fin = java.time.YearMonth.of(an, mois).atEndOfMonth();
        if (fin.isBefore(Maroc.today())) throw new BusinessException("La carte est expirée");
        if (!cvc.trim().matches("\\d{3,4}")) throw new BusinessException("Code de sécurité invalide");
    }

    /**
     * Étape 1 : enregistre la recharge « en attente » (avec un jeton unique par tentative : un double clic ne crédite qu'une fois).
     * Étape 2 : appelle le paiement simulé. Étape 3 : une seule transaction met à jour le statut et le solde.
     */
    public static Resultat recharger(long userId, String montantSaisi, String numero, String expiration, String cvc, String jeton) {
        if (jeton == null || !jeton.matches("[A-Za-z0-9]{16,64}")) throw new BusinessException("Demande invalide : rechargez la page");
        Utilisateur u = Database.get().tx(c -> UserRepository.parId(c, userId));
        BigDecimal montant = validerMontant(montantSaisi, u.solde());
        validerCarte(numero, expiration, cvc);

        long rechargeId;
        try {
            rechargeId = Database.get().tx(c -> {
                Utilisateur v = UserRepository.verrouiller(c, userId);
                if (v.solde().add(montant).compareTo(Params.dec("solde_max")) > 0)
                    throw new BusinessException("Le solde ne peut pas dépasser " + Fmt.nombre(Params.dec("solde_max")) + " DH");
                return TransactionRepository.insererRecharge(c, userId, montant, jeton, Maroc.now());
            });
        } catch (DataException e) {
            if (e.doublon()) throw new BusinessException("Cette recharge a déjà été traitée (un seul crédit est appliqué).");
            throw e;
        }

        PaiementSimule.Reponse rep = PaiementSimule.autoriser(numero);   // le numéro de carte n'est ni enregistré ni journalisé

        Ledger.Resultat[] credit = new Ledger.Resultat[1];
        Resultat res = Database.get().tx(c -> {
            Recharge r = TransactionRepository.verrouillerRecharge(c, rechargeId);
            LocalDateTime now = Maroc.now();
            if (r.statut() != StatutRecharge.EN_ATTENTE)   // par exemple expirée entre-temps : jamais de crédit
                return new Resultat(r.statut(), "Cette recharge n'est plus en attente (" + r.statut().label.toLowerCase() + "). Le solde n'a pas changé.",
                    UserRepository.parId(c, userId).solde(), rechargeId);
            switch (rep.issue()) {
                case ACCEPTE -> {
                    try {
                        credit[0] = Ledger.appliquer(c, userId, montant, TypeOp.RECHARGE, "Recharge par carte bancaire (paiement simulé)",
                            u.nomComplet(), rechargeId, null, true);
                    } catch (BusinessException e) {
                        TransactionRepository.majStatutRecharge(c, rechargeId, StatutRecharge.ECHOUEE, e.getMessage(), now);
                        return new Resultat(StatutRecharge.ECHOUEE, e.getMessage() + ". Votre solde n'a pas changé.",
                            UserRepository.parId(c, userId).solde(), rechargeId);
                    }
                    Faults.point(Faults.panneApresCredit, "après le crédit du solde");
                    TransactionRepository.majStatutRecharge(c, rechargeId, StatutRecharge.REUSSIE, null, now);
                    return new Resultat(StatutRecharge.REUSSIE, "Recharge réussie. Nouveau solde : " + Fmt.dh(credit[0].nouveauSolde()),
                        credit[0].nouveauSolde(), rechargeId);
                }
                case REFUSE -> {
                    TransactionRepository.majStatutRecharge(c, rechargeId, StatutRecharge.ECHOUEE, rep.message(), now);
                    return new Resultat(StatutRecharge.ECHOUEE, "Paiement refusé. Votre solde n'a pas changé", UserRepository.parId(c, userId).solde(), rechargeId);
                }
                case ABANDON -> {
                    TransactionRepository.majStatutRecharge(c, rechargeId, StatutRecharge.ANNULEE, rep.message(), now);
                    return new Resultat(StatutRecharge.ANNULEE, "Paiement annulé. Votre solde n'a pas changé", UserRepository.parId(c, userId).solde(), rechargeId);
                }
                default -> {
                    TransactionRepository.majStatutRecharge(c, rechargeId, StatutRecharge.EN_ATTENTE, rep.message(), now);
                    return new Resultat(StatutRecharge.EN_ATTENTE, "Paiement en attente de confirmation. Votre solde n'a pas changé pour l'instant",
                        UserRepository.parId(c, userId).solde(), rechargeId);
                }
            }
        });
        Journal.log(u.nomComplet(), "RECHARGE_" + res.statut().name(), Fmt.dh(montant) + " (recharge n° " + rechargeId + ")");
        if (credit[0] != null && credit[0].alerteSoldeBas()) EmailService.alerteSoldeBas(u, credit[0].nouveauSolde());
        return res;
    }

    /** Une recharge « en attente » depuis trop longtemps passe à « échouée » (F05) sans changer le solde. */
    public static int expirerRechargesEnAttente() {
        LocalDateTime now = Maroc.now();
        return Database.get().tx(c -> TransactionRepository.expirerEnAttente(c, now.minusMinutes(Params.integer("expiration_recharge_minutes")), now));
    }

    public record DonneesRecu(Recharge recharge, Operation operation, Utilisateur utilisateur) {}

    /** F22 : un étudiant n'accède qu'à ses propres reçus (recharges réussies uniquement). */
    public static DonneesRecu recu(long userId, long rechargeId) {
        return Database.get().tx(c -> {
            Recharge r = TransactionRepository.rechargeParId(c, rechargeId);
            if (r == null || r.userId() != userId) throw new AccesRefuseException();
            if (r.statut() != StatutRecharge.REUSSIE) throw new BusinessException("Aucun reçu : cette recharge n'a pas réussi");
            return new DonneesRecu(r, TransactionRepository.operationDeRecharge(c, rechargeId), UserRepository.parId(c, userId));
        });
    }
}
