package ma.emi.emiam.service;

import ma.emi.emiam.model.LigneHistorique;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.TransactionRepository;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** F06 solde et F07 historique. Le solde n'est jamais modifiable depuis l'interface : seul Ledger le change. */
public final class BalanceService {
    private BalanceService() {}

    /** Lève une exception si le solde ne peut pas être lu : l'écran affiche une erreur, jamais « 0,00 DH » par défaut. */
    public static BigDecimal solde(long userId) {
        Utilisateur u = Database.get().tx(c -> UserRepository.parId(c, userId));
        if (u == null) throw new BusinessException("Impossible de lire votre solde");
        return u.solde();
    }

    public static Utilisateur utilisateur(long userId) {
        return Database.get().tx(c -> UserRepository.parId(c, userId));
    }

    /** F07 : de la plus récente à la plus ancienne, filtres par type (RECHARGE, REPAS, REMBOURSEMENT, AJUSTEMENT) et par période. */
    public static List<LigneHistorique> historique(long userId, String type, LocalDate du, LocalDate au) {
        RechargeService.expirerRechargesEnAttente();
        List<LigneHistorique> toutes = Database.get().tx(c -> TransactionRepository.historique(c, userId));
        return toutes.stream()
            .filter(l -> type == null || type.isBlank() || type.equals(l.typeCode()))
            .filter(l -> du == null || !l.date().toLocalDate().isBefore(du))
            .filter(l -> au == null || !l.date().toLocalDate().isAfter(au))
            .toList();
    }

    public static LocalDateTime derniereOperation(long userId) {
        List<LigneHistorique> h = historique(userId, null, null, null);
        return h.isEmpty() ? null : h.get(0).date();
    }
}
