package ma.emi.emiam.view;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.controller.Ctx;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.service.BalanceService;
import ma.emi.emiam.service.Params;

import java.math.BigDecimal;
import java.util.List;

import static ma.emi.emiam.view.Html.esc;

/** Gabarit commun : en-tête, navigation (barre du bas sur mobile, barre du haut sur ordinateur), bandeau de solde, messages. */
public final class Layout {
    private Layout() {}

    private record Item(String href, String label, String cle) {}

    private static List<Item> nav(Role r) {
        return switch (r) {
            case ETUDIANT -> List.of(new Item("/solde", "Solde", "solde"), new Item("/recharge", "Recharger", "recharge"),
                new Item("/menus", "Menus", "menus"), new Item("/reservations", "Réservations", "reservations"),
                new Item("/historique", "Historique", "historique"));
            case REGISSEUR -> List.of(new Item("/regisseur/tableau-de-bord", "Tableau de bord", "dashboard"), new Item("/regisseur/controle", "Contrôle QR", "controle"),
                new Item("/regisseur/menus", "Menus", "menus"), new Item("/regisseur/etudiants", "Étudiants", "etudiants"),
                new Item("/regisseur/export", "Exports", "export"), new Item("/regisseur/parametres", "Paramètres", "parametres"));
            case ADMINISTRATEUR -> List.of(new Item("/admin/utilisateurs", "Comptes", "comptes"), new Item("/admin/parametres", "Paramètres", "parametres"),
                new Item("/admin/journal", "Journal", "journal"), new Item("/admin/verification", "Vérification", "verification"));
        };
    }

    private static String entete() {
        return "<!doctype html><html lang=\"fr\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
            + "<link rel=\"stylesheet\" href=\"/static/emiam.css\"><script src=\"/static/app.js\" defer></script>";
    }

    private static String flash(Ctx c) {
        String m = c.session.flashMsg;
        if (m == null) return "";
        String t = c.session.flashType == null ? "info" : c.session.flashType;
        c.session.flashMsg = null;
        c.session.flashType = null;
        return Html.alerte(t, m);
    }

    public static String page(Ctx c, String titre, String actif, String contenu) {
        StringBuilder sb = new StringBuilder(entete());
        sb.append("<title>").append(esc(titre)).append(" · Emiam</title></head><body><header class=\"top\"><a class=\"brand\" href=\"/\"><span class=\"logo\">Emiam</span>")
          .append("<span class=\"tag\">Restaurant EMI</span></a>");
        List<Item> items = nav(c.user.role());
        sb.append("<nav class=\"menu-haut\" aria-label=\"Navigation\">");
        for (Item i : items) sb.append("<a href=\"").append(i.href()).append("\"").append(i.cle().equals(actif) ? " class=\"actif\"" : "").append(">").append(esc(i.label())).append("</a>");
        sb.append("</nav><div class=\"compte\"><a href=\"/profil\" class=\"").append("profil".equals(actif) ? "actif" : "").append("\">").append(esc(c.user.nomComplet()))
          .append(" <small>(").append(esc(c.user.role().label)).append(")</small></a>")
          .append("<form method=\"post\" action=\"/deconnexion\">").append(Html.csrf(c)).append("<button class=\"btn btn-light btn-sm\">Se déconnecter</button></form></div></header>");
        if (c.user.role() == Role.ETUDIANT) {
            try {
                BigDecimal s = BalanceService.solde(c.user.id());
                sb.append("<div class=\"solde-bandeau\"><span>Solde : <strong>").append(Fmt.dh(s)).append("</strong></span></div>");
            } catch (RuntimeException e) {
                sb.append("<div class=\"solde-bandeau erreur\"><span>Solde indisponible. Impossible de lire votre solde, réessayez plus tard.</span></div>");
            }
            if (c.user.alerteEnvoyee())
                sb.append("<div class=\"alert alert-warn bandeau-alerte\">Votre solde est inférieur à ").append(Fmt.nombre(Params.dec("seuil_alerte")))
                  .append(" DH. <a href=\"/recharge\">Recharger mon solde</a></div>");
        }
        sb.append("<main>").append(flash(c)).append(contenu).append("</main>");
        sb.append("<nav class=\"menu-bas\" aria-label=\"Navigation mobile\">");
        for (Item i : items) sb.append("<a href=\"").append(i.href()).append("\"").append(i.cle().equals(actif) ? " class=\"actif\"" : "").append(">").append(esc(i.label())).append("</a>");
        sb.append("<a href=\"/profil\"").append("profil".equals(actif) ? " class=\"actif\"" : "").append(">Profil</a></nav>");
        sb.append("<footer>École Mohammadia d'Ingénieurs · Emiam, projet de Génie Logiciel</footer></body></html>");
        return sb.toString();
    }

    /** Pages d'authentification : écran divisé sur ordinateur (panneau d'accueil + formulaire), colonne seule sur mobile. */
    public static String auth(Ctx c, String titre, String contenu) {
        return entete() + "<title>" + esc(titre) + " · Emiam</title></head><body class=\"auth\"><div class=\"auth-grille\">"
            + "<aside class=\"auth-panneau\"><div class=\"logo grand\">Emiam</div><h2>Votre carte resto, à portée de main.</h2>"
            + "<p>Rechargez votre carte du restaurant de l'EMI et réservez vos repas depuis votre téléphone, à toute heure.</p>"
            + "<div class=\"carte-deco\"><span>Carte restaurant</span><strong>EMI</strong></div></aside>"
            + "<section class=\"auth-form\"><div class=\"entete-auth\"><span class=\"logo\">Emiam</span><span class=\"tag\">Restaurant EMI</span></div>"
            + flash(c) + contenu + "<p class=\"pied\">École Mohammadia d'Ingénieurs</p></section></div></body></html>";
    }

    public static String erreur(Ctx c, int status, String message) {
        String corps = "<div class=\"card centre\"><h1>" + (status == 403 ? "Accès refusé" : status == 404 ? "Page introuvable" : status >= 500 ? "Erreur" : "Oups")
            + "</h1>" + Html.alerte("error", message) + "<p><a class=\"btn btn-primary\" href=\"/\">Retour à l'accueil</a></p></div>";
        if (c.session != null && c.user != null) return page(c, "Erreur", "", corps);
        return entete() + "<title>Erreur · Emiam</title></head><body><main>" + corps + "</main></body></html>";
    }
}
