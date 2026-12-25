package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Service;
import ma.emi.emiam.model.TypeOp;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.DataException;
import ma.emi.emiam.repository.MenuRepository;
import ma.emi.emiam.repository.ReservationRepository;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** F08 gestion des menus par le régisseur, F09 prix, places et délais, F10 retrait avec remboursement, F11 consultation par l'étudiant. */
public final class MenuService {
    private MenuService() {}

    public record Saisie(String date, String service, String description, String prix, String places, String heure,
                         String delaiReservation, String delaiAnnulation) {}

    public record VueService(Service service, Menu menu, String etat) {}

    public static LocalDateTime limiteReservation(Menu m) {
        int h = m.delaiReservationH() != null ? m.delaiReservationH() : Params.integer("delai_reservation_h");
        return m.debut().minusHours(h);
    }

    public static LocalDateTime limiteAnnulation(Menu m) {
        int h = m.delaiAnnulationH() != null ? m.delaiAnnulationH() : Params.integer("delai_annulation_h");
        return m.debut().minusHours(h);
    }

    public static LocalDateTime limiteAnnulation(ResaLigne r) {
        int h = r.delaiAnnulationH() != null ? r.delaiAnnulationH() : Params.integer("delai_annulation_h");
        return r.debut().minusHours(h);
    }

    /** disponible, complet, fermé ou déjà réservé. */
    public static String etat(Menu m, boolean dejaReserve, LocalDateTime now) {
        if (dejaReserve) return "DEJA_RESERVE";
        if (now.isAfter(limiteReservation(m))) return "FERME";
        if (m.restantes() <= 0) return "COMPLET";
        return "DISPONIBLE";
    }

    // ---------- consultation étudiant (F11) ----------
    public static LocalDate dernierJourAffiche() { return Maroc.today().plusDays(Params.integer("jours_menus") - 1L); }

    public static List<VueService> menusDuJour(long userId, LocalDate jour) {
        LocalDateTime now = Maroc.now();
        return Database.get().tx(c -> {
            List<Menu> menus = MenuRepository.entre(c, jour, jour, true);
            Set<Long> reserves = ReservationRepository.menusReserves(c, userId, jour, jour);
            List<VueService> out = new ArrayList<>();
            for (Service s : Service.values()) {
                Menu m = menus.stream().filter(x -> x.service() == s).findFirst().orElse(null);
                out.add(new VueService(s, m, m == null ? "AUCUN" : etat(m, reserves.contains(m.id()), now)));
            }
            return out;
        });
    }

    // ---------- gestion régisseur (F08, F09) ----------
    private record Valeurs(LocalDate date, Service service, String description, BigDecimal prix, int places, LocalTime heure,
                           Integer delaiRes, Integer delaiAnn) {}

    private static Integer delai(String s, String nom) {
        if (s == null || s.isBlank()) return null;
        try {
            int n = Integer.parseInt(s.trim());
            if (n < 0 || n > 720) throw new NumberFormatException();
            return n;
        } catch (NumberFormatException e) {
            throw new BusinessException("Le délai de " + nom + " doit être un nombre d'heures entier (laisser vide pour la valeur par défaut)");
        }
    }

    private static Valeurs valider(Saisie s, boolean avecDateService) {
        LocalDate date = null;
        Service service = null;
        if (avecDateService) {
            date = Fmt.parseDate(s.date());
            if (date == null) throw new BusinessException("Date invalide (format JJ/MM/AAAA)");
            try {
                service = Service.valueOf(s.service());
            } catch (RuntimeException e) {
                throw new BusinessException("Choisissez un service : petit-déjeuner, déjeuner ou dîner");
            }
        }
        String desc = s.description() == null ? "" : s.description().trim();
        if (desc.isEmpty() || desc.length() > 500) throw new BusinessException("La description doit contenir de 1 à 500 caractères");
        BigDecimal prix = Fmt.parseMontant(s.prix());
        if (prix == null || prix.signum() <= 0) throw new BusinessException("Le prix doit être supérieur à 0 (2 décimales au plus)");
        int places;
        try {
            places = Integer.parseInt(s.places().trim());
            if (places < 1 || places > 100000) throw new NumberFormatException();
        } catch (RuntimeException e) {
            throw new BusinessException("Le nombre de places doit être un entier supérieur ou égal à 1");
        }
        LocalTime heure;
        try {
            heure = LocalTime.parse(s.heure().trim());
        } catch (DateTimeParseException | NullPointerException e) {
            throw new BusinessException("L'heure de début est invalide (format HH:MM)");
        }
        return new Valeurs(date, service, desc, prix, places, heure, delai(s.delaiReservation(), "réservation"), delai(s.delaiAnnulation(), "annulation"));
    }

    public static long creer(String auteur, Saisie s) {
        Valeurs v = valider(s, true);
        if (v.date().isBefore(Maroc.today())) throw new BusinessException("La date d'un menu ne peut pas être dans le passé");
        try {
            long id = Database.get().tx(c -> {
                if (MenuRepository.parDateService(c, v.date(), v.service()) != null)
                    throw new BusinessException("Un menu existe déjà pour cette date et ce service");
                return MenuRepository.inserer(c, v.date(), v.service(), v.description(), v.prix(), v.places(), v.heure(), v.delaiRes(), v.delaiAnn());
            });
            Journal.log(auteur, "MENU_CREE", v.service().label + " du " + Fmt.date(v.date()));
            return id;
        } catch (DataException e) {
            if (e.doublon()) throw new BusinessException("Un menu existe déjà pour cette date et ce service");
            throw e;
        }
    }

    public static void modifier(String auteur, long id, Saisie s) {
        Valeurs v = valider(s, false);
        Database.get().tx(c -> {
            Menu m = MenuRepository.verrouiller(c, id);
            if (m == null) throw new BusinessException("Menu introuvable");
            if (m.date().isBefore(Maroc.today())) throw new BusinessException("Un menu dont la date est passée ne peut plus être modifié");
            if (m.reservees() > 0 && v.prix().compareTo(m.prix()) != 0)
                throw new BusinessException("Le prix ne peut plus être modifié : des réservations existent déjà");
            if (v.places() < m.reservees())
                throw new BusinessException("Les places ne peuvent pas descendre sous le nombre de réservations (" + m.reservees() + ")");
            MenuRepository.modifier(c, id, v.description(), v.prix(), v.places(), v.heure(), v.delaiRes(), v.delaiAnn());
            return null;
        });
        Journal.log(auteur, "MENU_MODIFIE", "menu n° " + id);
    }

    public static void publier(String auteur, long id) {
        Database.get().tx(c -> {
            Menu m = MenuRepository.verrouiller(c, id);
            if (m == null) throw new BusinessException("Menu introuvable");
            if (m.date().isBefore(Maroc.today())) throw new BusinessException("Un menu dont la date est passée ne peut plus être modifié");
            MenuRepository.majEtat(c, id, true);
            return null;
        });
        Journal.log(auteur, "MENU_PUBLIE", "menu n° " + id);
    }

    public static Menu parId(long id) {
        return Database.get().tx(c -> MenuRepository.parId(c, id));
    }

    public static List<Menu> listePourRegisseur() {
        return Database.get().tx(c -> MenuRepository.depuis(c, Maroc.today().minusDays(7)));
    }

    /** F10 : retire un menu de la publication ; chaque réservation confirmée est annulée et remboursée en totalité, sans condition de délai. */
    public static int retirer(String auteur, long id) {
        record Rembourse(Utilisateur u, ResaLigne r, Ledger.Resultat res) {}
        List<Rembourse> faits = new ArrayList<>();
        Database.get().tx(c -> {
            faits.clear();
            Menu m = MenuRepository.verrouiller(c, id);
            if (m == null) throw new BusinessException("Menu introuvable");
            if (m.date().isBefore(Maroc.today())) throw new BusinessException("Un menu dont la date est passée ne peut plus être modifié");
            if (!m.publie()) throw new BusinessException("Ce menu n'est pas publié");
            for (ResaLigne r : ReservationRepository.confirmeesDuMenu(c, id)) {
                if (r.entreeValidee()) continue;   // repas déjà servi : pas de remboursement
                ReservationRepository.annuler(c, r.id(), Maroc.now());
                Ledger.Resultat res = Ledger.appliquer(c, r.userId(), r.prix(), TypeOp.REMBOURSEMENT,
                    "Remboursement : " + r.service().label + " du " + Fmt.date(r.date()) + " (menu retiré par le régisseur)", auteur, null, r.id(), false);
                faits.add(new Rembourse(UserRepository.parId(c, r.userId()), r, res));
            }
            Faults.point(Faults.panneApresRemboursement, "après les remboursements");
            MenuRepository.majEtat(c, id, false);
            return null;
        });
        for (Rembourse f : faits) {
            EmailService.operationReservation(f.u(), f.r(), "Annulation par le régisseur (remboursement)", f.res().nouveauSolde());
            if (f.res().alerteSoldeBas()) EmailService.alerteSoldeBas(f.u(), f.res().nouveauSolde());
        }
        Journal.log(auteur, "MENU_RETIRE", "menu n° " + id + ", " + faits.size() + " réservation(s) remboursée(s)");
        return faits.size();
    }

    public static void supprimer(String auteur, long id) {
        Database.get().tx(c -> {
            Menu m = MenuRepository.verrouiller(c, id);
            if (m == null) throw new BusinessException("Menu introuvable");
            if (m.reservees() > 0)
                throw new BusinessException("Ce menu a des réservations confirmées : retirez-le d'abord (les étudiants seront remboursés)");
            MenuRepository.supprimer(c, id);
            return null;
        });
        Journal.log(auteur, "MENU_SUPPRIME", "menu n° " + id);
    }
}
