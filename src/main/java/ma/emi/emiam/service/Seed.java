package ma.emi.emiam.service;

import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Service;
import ma.emi.emiam.model.TypeOp;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MenuRepository;
import ma.emi.emiam.repository.UserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Données de démonstration (comptes de test et menus de la semaine), créées une seule fois si la base est vide. */
public final class Seed {
    private Seed() {}

    private static final String[] PETIT = {"Msemen, confiture, thé à la menthe", "Pain complet, œuf, fromage, jus d'orange", "Baghrir, miel, lait",
        "Harcha, fromage frais, café au lait", "Crêpes, chocolat, banane", "Pain, olives, huile d'olive, thé", "Croissant, yaourt, jus de pomme"};
    private static final String[] DEJ = {"Tajine de poulet aux olives, riz, fruit", "Couscous aux sept légumes, yaourt", "Spaghetti bolognaise, salade, fruit",
        "Poisson pané, purée, citron", "Brochettes de dinde, frites, salade", "Lentilles, omelette, pain", "Poulet rôti, riz pilaf, dessert"};
    private static final String[] DIN = {"Soupe de légumes, kefta, salade", "Pizza, salade verte, yaourt", "Harira, dattes, sandwich thon",
        "Omelette, frites, fruit", "Tajine de légumes, semoule, fruit", "Pâtes au fromage, salade", "Poulet grillé, riz, salade"};

    /** Crée les 4 comptes de démonstration absents (admin, régisseur, 2 étudiants) puis les menus manquants des prochains jours. */
    public static void creerSiVide() {
        PasswordHasher.Hache admin = PasswordHasher.hacher("Admin2026");
        PasswordHasher.Hache regi = PasswordHasher.hacher("Regisseur2026");
        PasswordHasher.Hache etu = PasswordHasher.hacher("Etudiant2026");
        boolean cree = Database.get().tx(c -> {
            var now = Maroc.now();
            boolean n = false;
            if (!UserRepository.emailExiste(c, "admin@emi.ac.ma")) {
                UserRepository.creer(c, "Emiam", "Admin", "admin@emi.ac.ma", "ADMIN01", admin.hash(), admin.sel(), Role.ADMINISTRATEUR, true, now); n = true;
            }
            if (!UserRepository.emailExiste(c, "regisseur@emi.ac.ma")) {
                UserRepository.creer(c, "Idrissi", "Karim", "regisseur@emi.ac.ma", "REGIE01", regi.hash(), regi.sel(), Role.REGISSEUR, true, now); n = true;
            }
            if (!UserRepository.emailExiste(c, "etudiant1@emi.ac.ma")) {
                long e1 = UserRepository.creer(c, "Benali", "Youssef", "etudiant1@emi.ac.ma", "EMI2026001", etu.hash(), etu.sel(), Role.ETUDIANT, true, now);
                Ledger.appliquer(c, e1, new BigDecimal("150.00"), TypeOp.AJUSTEMENT, "Ajustement par Système : solde initial de démonstration", "Système", null, null, false); n = true;
            }
            if (!UserRepository.emailExiste(c, "etudiant2@emi.ac.ma")) {
                long e2 = UserRepository.creer(c, "Alaoui", "Salma", "etudiant2@emi.ac.ma", "EMI2026002", etu.hash(), etu.sel(), Role.ETUDIANT, true, now);
                Ledger.appliquer(c, e2, new BigDecimal("10.00"), TypeOp.AJUSTEMENT, "Ajustement par Système : solde initial de démonstration", "Système", null, null, false); n = true;
            }
            return n;
        });
        int menus = completerMenus();
        if (cree || menus > 0) Journal.log("système", "DONNEES_DEMO", (cree ? "comptes de démonstration créés ; " : "") + menus + " menu(s) créé(s)");
    }

    /** Crée (et publie) les menus manquants d'aujourd'hui aux jours suivants : la démonstration marche quel que soit le jour du lancement. */
    public static int completerMenus() {
        return Database.get().tx(c -> {
            int crees = 0;
            LocalDate today = Maroc.today();
            for (int i = 0; i < Params.integer("jours_menus"); i++) {
                LocalDate d = today.plusDays(i);
                int k = d.getDayOfWeek().getValue() - 1;
                for (Service s : Service.values()) {
                    if (MenuRepository.parDateService(c, d, s) != null) continue;
                    String desc = switch (s) { case PETIT_DEJEUNER -> PETIT[k]; case DEJEUNER -> DEJ[k]; case DINER -> DIN[k]; };
                    BigDecimal prix = switch (s) { case PETIT_DEJEUNER -> new BigDecimal("8.00"); case DEJEUNER -> new BigDecimal("15.00"); case DINER -> new BigDecimal("12.50"); };
                    int places = switch (s) { case PETIT_DEJEUNER -> 60; case DEJEUNER -> 150; case DINER -> 100; };
                    if (i == 1 && s == Service.DINER) { desc = "Pastilla au poulet, salade, fruit (menu de démonstration : 1 seule place)"; places = 1; }
                    long id = MenuRepository.inserer(c, d, s, desc, prix, places, s.debutParDefaut, null, null);
                    MenuRepository.majEtat(c, id, true);
                    crees++;
                }
            }
            return crees;
        });
    }
}
