package ma.emi.emiam.controller;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.service.AdjustmentService;
import ma.emi.emiam.service.AdminService;
import ma.emi.emiam.service.BalanceService;
import ma.emi.emiam.service.BusinessException;
import ma.emi.emiam.service.ExportService;
import ma.emi.emiam.service.MenuService;
import ma.emi.emiam.service.Params;
import ma.emi.emiam.service.StatsService;
import ma.emi.emiam.view.RegisseurView;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static ma.emi.emiam.controller.Router.Acces.REGISSEUR;

/** Écrans du régisseur : tableau de bord, menus, étudiants, ajustements, exports, paramètres. */
public final class RegisseurController {
    private RegisseurController() {}

    static Map<String, String> valeurs(Ctx c, String... cles) {
        Map<String, String> v = new HashMap<>();
        for (String k : cles) v.put(k, c.f(k));
        return v;
    }

    private static MenuService.Saisie saisie(Ctx c) {
        return new MenuService.Saisie(c.f("date"), c.f("service"), c.f("description"), c.f("prix"), c.f("places"), c.f("heure"), c.f("delaiReservation"), c.f("delaiAnnulation"));
    }

    private static Map<String, String> valeursMenu(Menu m) {
        Map<String, String> v = new HashMap<>();
        v.put("description", m.description());
        v.put("prix", m.prix().toPlainString());
        v.put("places", String.valueOf(m.places()));
        v.put("heure", m.heureDebut().toString());
        v.put("delaiReservation", m.delaiReservationH() == null ? "" : String.valueOf(m.delaiReservationH()));
        v.put("delaiAnnulation", m.delaiAnnulationH() == null ? "" : String.valueOf(m.delaiAnnulationH()));
        return v;
    }

    private static Menu menuOuErreur(Ctx c, long id) {
        Menu m = MenuService.parId(id);
        if (m == null) throw new HttpError(404, "Menu introuvable");
        return m;
    }

    /** Applique les valeurs modifiées d'une page de paramètres et retourne un message d'erreur éventuel (null si tout est enregistré). */
    static String enregistrerParametres(Ctx c, Role role, String auteur) {
        try {
            for (Params.Def d : Params.DEFS) {
                if (d.editeur() != role || !c.form.containsKey(d.cle())) continue;
                String nouveau = c.f(d.cle());
                if (!nouveau.equals(Params.str(d.cle()))) Params.modifier(d.cle(), nouveau, auteur);
            }
            return null;
        } catch (BusinessException e) {
            return e.getMessage();
        }
    }

    public static void register(Router r) {
        r.get("/regisseur/tableau-de-bord", REGISSEUR, c -> {
            LocalDate d = Fmt.parseDate(c.q("date"));
            if (d == null) d = Maroc.today();
            c.html(200, RegisseurView.dashboard(c, StatsService.tableauDeBord(d, c.q("q")), c.q("q")));
        });

        // ----- contrôle à l'entrée par QR code -----
        r.get("/regisseur/controle", REGISSEUR, c -> {
            String code = c.q("code");
            c.html(200, RegisseurView.controle(c, code, code.isBlank() ? null : ma.emi.emiam.service.ControleService.verifier(code), false));
        });
        r.post("/regisseur/controle/valider", REGISSEUR, c ->
            c.html(200, RegisseurView.controle(c, "", ma.emi.emiam.service.ControleService.validerEntree(c.user, c.f("code")), true)));

        // ----- menus (F08, F09, F10) -----
        r.get("/regisseur/menus", REGISSEUR, c -> c.html(200, RegisseurView.menus(c, MenuService.listePourRegisseur())));
        r.get("/regisseur/menus/nouveau", REGISSEUR, c -> c.html(200, RegisseurView.menuForm(c, null, new HashMap<>(Map.of("date", Maroc.today().toString(), "heure", "12:30", "places", "100")), null)));
        r.post("/regisseur/menus/nouveau", REGISSEUR, c -> {
            try {
                MenuService.creer(c.user.nomComplet(), saisie(c));
                c.flash("success", "Menu créé en brouillon. Publiez-le pour le rendre visible aux étudiants.");
                c.redirect("/regisseur/menus");
            } catch (BusinessException e) {
                c.html(200, RegisseurView.menuForm(c, null, valeurs(c, "date", "service", "description", "prix", "places", "heure", "delaiReservation", "delaiAnnulation"), e.getMessage()));
            }
        });
        r.get("/regisseur/menus/modifier", REGISSEUR, c -> {
            Menu m = menuOuErreur(c, c.qLong("id", -1));
            c.html(200, RegisseurView.menuForm(c, m, valeursMenu(m), null));
        });
        r.post("/regisseur/menus/modifier", REGISSEUR, c -> {
            long id = c.fLong("id", -1);
            try {
                MenuService.modifier(c.user.nomComplet(), id, saisie(c));
                c.flash("success", "Menu modifié");
                c.redirect("/regisseur/menus");
            } catch (BusinessException e) {
                c.html(200, RegisseurView.menuForm(c, menuOuErreur(c, id), valeurs(c, "description", "prix", "places", "heure", "delaiReservation", "delaiAnnulation"), e.getMessage()));
            }
        });
        r.post("/regisseur/menus/publier", REGISSEUR, c -> {
            try {
                MenuService.publier(c.user.nomComplet(), c.fLong("id", -1));
                c.flash("success", "Menu publié : il est visible par les étudiants.");
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/regisseur/menus");
        });
        r.get("/regisseur/menus/retirer", REGISSEUR, c -> {
            Menu m = menuOuErreur(c, c.qLong("id", -1));
            c.html(200, RegisseurView.confirmerMenu(c, m, "/regisseur/menus/retirer", "Retirer ce menu de la publication ?",
                m.reservees() > 0 ? m.reservees() + " réservation(s) confirmée(s) vont être annulées et remboursées en totalité, sans condition de délai ; les étudiants seront prévenus par email."
                    : "Aucune réservation confirmée : le menu repasse simplement en brouillon.", "Retirer le menu"));
        });
        r.post("/regisseur/menus/retirer", REGISSEUR, c -> {
            try {
                int n = MenuService.retirer(c.user.nomComplet(), c.fLong("id", -1));
                c.flash("success", "Menu retiré. " + n + " réservation(s) annulée(s) et remboursée(s).");
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/regisseur/menus");
        });
        r.get("/regisseur/menus/supprimer", REGISSEUR, c -> {
            Menu m = menuOuErreur(c, c.qLong("id", -1));
            c.html(200, RegisseurView.confirmerMenu(c, m, "/regisseur/menus/supprimer", "Supprimer ce menu ?", "Suppression définitive. Impossible si des réservations confirmées existent.", "Supprimer le menu"));
        });
        r.post("/regisseur/menus/supprimer", REGISSEUR, c -> {
            try {
                MenuService.supprimer(c.user.nomComplet(), c.fLong("id", -1));
                c.flash("success", "Menu supprimé");
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/regisseur/menus");
        });

        // ----- étudiants et ajustements (F24, F25) -----
        r.get("/regisseur/etudiants", REGISSEUR, c -> {
            int page = (int) Math.max(0, c.qLong("page", 0));
            c.html(200, RegisseurView.etudiants(c, AdminService.etudiants(c.q("q"), page, 20), c.q("q"), page, AdminService.nombreEtudiants(c.q("q")), 20));
        });
        r.get("/regisseur/etudiants/historique", REGISSEUR, c -> {
            Utilisateur u = AdminService.parId(c.qLong("id", -1));
            if (u == null || u.role() != Role.ETUDIANT) throw new HttpError(404, "Étudiant introuvable");
            c.html(200, RegisseurView.historiqueEtudiant(c, u, BalanceService.historique(u.id(), null, null, null)));
        });
        r.get("/regisseur/ajustement", REGISSEUR, c -> {
            Utilisateur u = AdminService.parId(c.qLong("id", -1));
            if (u == null || u.role() != Role.ETUDIANT) throw new HttpError(404, "Étudiant introuvable");
            c.html(200, RegisseurView.ajustement(c, u, new HashMap<>(), null));
        });
        r.post("/regisseur/ajustement", REGISSEUR, c -> {
            Utilisateur u = AdminService.parId(c.fLong("id", -1));
            if (u == null || u.role() != Role.ETUDIANT) throw new HttpError(404, "Étudiant introuvable");
            boolean ajout = !"retrait".equals(c.f("sens"));
            try {
                var montant = AdjustmentService.valider(c.f("montant"), c.f("motif"));
                AdjustmentService.verifier(u, ajout, montant);
                if (c.f("etape").equals("valider")) {      // l'ajustement n'est enregistré qu'après confirmation
                    AdjustmentService.ajuster(c.user, u.id(), ajout, c.f("montant"), c.f("motif"));
                    c.flash("success", "Ajustement enregistré pour " + u.nomComplet() + ".");
                    c.redirect("/regisseur/etudiants/historique?id=" + u.id());
                } else {
                    c.html(200, RegisseurView.ajustementConfirmation(c, u, ajout, montant, c.f("motif")));
                }
            } catch (BusinessException e) {
                c.html(200, RegisseurView.ajustement(c, u, valeurs(c, "sens", "montant", "motif"), e.getMessage()));
            }
        });

        // ----- export (F31) -----
        r.get("/regisseur/export", REGISSEUR, c -> c.html(200, RegisseurView.export(c, c.q("type"), c.q("du"), c.q("au"))));
        r.get("/regisseur/export/fichier", REGISSEUR, c -> {
            try {
                LocalDate du = Fmt.parseDate(c.q("du")), au = Fmt.parseDate(c.q("au"));
                ExportService.Fichier f = c.q("type").equals("recharges") ? ExportService.recharges(du, au, c.q("format")) : ExportService.reservations(du, au, c.q("format"));
                if (f == null) {
                    c.flash("warn", "Aucune donnée sur cette période");
                    c.redirect("/regisseur/export?type=" + c.q("type") + "&du=" + c.q("du") + "&au=" + c.q("au"));
                    return;
                }
                c.fichier(f.contentType(), f.nom(), f.donnees());
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
                c.redirect("/regisseur/export");
            }
        });

        // ----- paramètres du régisseur (tableau 4.4) -----
        r.get("/regisseur/parametres", REGISSEUR, c -> c.html(200, RegisseurView.parametres(c, Role.REGISSEUR, null, null)));
        r.post("/regisseur/parametres", REGISSEUR, c -> {
            String e = enregistrerParametres(c, Role.REGISSEUR, c.user.nomComplet());
            c.html(200, RegisseurView.parametres(c, Role.REGISSEUR, e, e == null ? "Paramètres enregistrés" : null));
        });
    }
}
