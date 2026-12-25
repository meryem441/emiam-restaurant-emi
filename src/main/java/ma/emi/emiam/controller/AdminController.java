package ma.emi.emiam.controller;

import ma.emi.emiam.model.Role;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.service.AdminService;
import ma.emi.emiam.service.BusinessException;
import ma.emi.emiam.service.Journal;
import ma.emi.emiam.service.Maintenance;
import ma.emi.emiam.view.RegisseurView;

import static ma.emi.emiam.controller.Router.Acces.ADMIN;

/** Écrans de l'administrateur : comptes et rôles (F03), paramètres techniques, journal (NF12), vérification des soldes (NF14), sauvegarde. */
public final class AdminController {
    private AdminController() {}

    private static void liste(Ctx c, String erreur) {
        int page = (int) Math.max(0, c.qLong("page", 0));
        c.html(200, RegisseurView.utilisateurs(c, AdminService.utilisateurs(c.q("q"), page, 20), c.q("q"), page, AdminService.nombreUtilisateurs(c.q("q")), 20, erreur));
    }

    public static void register(Router r) {
        r.get("/admin/utilisateurs", ADMIN, c -> liste(c, null));
        r.post("/admin/utilisateurs/creer", ADMIN, c -> {
            try {
                AdminService.creerRegisseur(c.user.nomComplet(), c.f("nom"), c.f("prenom"), c.f("email"), c.f("identifiant"), c.raw("mdp"));
                c.flash("success", "Compte régisseur créé");
                c.redirect("/admin/utilisateurs");
            } catch (BusinessException e) {
                liste(c, e.getMessage());
            }
        });
        r.post("/admin/utilisateurs/role", ADMIN, c -> {
            try {
                long id = c.fLong("id", -1);
                AdminService.changerRole(c.user.nomComplet(), id, Role.valueOf(c.f("role")));
                SessionStore.fermerSessionsDe(id == c.user.id() ? -1 : id);
                c.flash("success", "Rôle modifié");
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            } catch (IllegalArgumentException e) {
                c.flash("error", "Rôle invalide");
            }
            c.redirect("/admin/utilisateurs");
        });
        r.post("/admin/utilisateurs/actif", ADMIN, c -> {
            try {
                boolean actif = c.f("actif").equals("1");
                long id = c.fLong("id", -1);
                AdminService.changerActif(c.user.nomComplet(), id, actif);
                if (!actif) SessionStore.fermerSessionsDe(id);
                c.flash("success", actif ? "Compte réactivé" : "Compte désactivé : il ne peut plus se connecter, son historique est conservé.");
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/admin/utilisateurs");
        });
        r.post("/admin/utilisateurs/anonymiser", ADMIN, c -> {
            try {
                long id = c.fLong("id", -1);
                AdminService.anonymiser(c.user.nomComplet(), id);
                SessionStore.fermerSessionsDe(id);
                c.flash("success", "Compte anonymisé (l'historique financier est conservé)");
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/admin/utilisateurs");
        });

        r.get("/admin/parametres", ADMIN, c -> c.html(200, RegisseurView.parametres(c, Role.ADMINISTRATEUR, null, null)));
        r.post("/admin/parametres", ADMIN, c -> {
            String e = RegisseurController.enregistrerParametres(c, Role.ADMINISTRATEUR, c.user.nomComplet());
            c.html(200, RegisseurView.parametres(c, Role.ADMINISTRATEUR, e, e == null ? "Paramètres enregistrés" : null));
        });

        r.get("/admin/journal", ADMIN, c -> c.html(200, RegisseurView.journal(c, Journal.recents(200))));
        r.get("/admin/verification", ADMIN, c -> c.html(200, RegisseurView.verification(c, AdminService.verifierSoldes(), Database.get().dialect == Database.Dialect.H2)));
        r.post("/admin/sauvegarde", ADMIN, c -> {
            try {
                c.flash("success", "Sauvegarde créée : " + Maintenance.sauvegarder());
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/admin/verification");
        });
    }
}
