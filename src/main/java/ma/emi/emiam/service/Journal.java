package ma.emi.emiam.service;

import ma.emi.emiam.Maroc;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MiscRepository;

import java.util.List;

/** Journal des actions sensibles (NF12) : connexions, recharges, réservations, annulations, ajustements, changements de rôle. */
public final class Journal {
    private Journal() {}

    public static void log(String auteur, String evenement, String details) {
        try {
            Database.get().tx(c -> {
                MiscRepository.journal(c, Maroc.now(), auteur, evenement, details);
                return null;
            });
        } catch (RuntimeException e) {
            System.err.println("Journal indisponible : " + e.getMessage());
        }
    }

    public static List<MiscRepository.Entree> recents(int n) {
        return Database.get().tx(c -> MiscRepository.journalRecent(c, n));
    }
}
