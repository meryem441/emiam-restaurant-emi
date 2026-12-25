package ma.emi.emiam.view;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.controller.Ctx;
import ma.emi.emiam.model.LigneHistorique;
import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Service;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.MiscRepository;
import ma.emi.emiam.repository.TransactionRepository;
import ma.emi.emiam.service.Params;
import ma.emi.emiam.service.StatsService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static ma.emi.emiam.view.Html.esc;

/** Écrans du régisseur et de l'administrateur. */
public final class RegisseurView {
    private RegisseurView() {}

    private static String err(String e) { return e == null || e.isEmpty() ? "" : Html.alerte("error", e); }

    // ---------- tableau de bord (F16) ----------
    public static String dashboard(Ctx c, StatsService.Tableau t, String q) {
        StringBuilder sb = new StringBuilder("<h1>Tableau de bord</h1><div class=\"card\"><form method=\"get\" action=\"/regisseur/tableau-de-bord\" class=\"recherche\">")
            .append("<input type=\"date\" name=\"date\" value=\"").append(t.date()).append("\" aria-label=\"Date\"><input type=\"search\" name=\"q\" placeholder=\"Rechercher un étudiant (nom, prénom, identifiant)\" value=\"")
            .append(esc(q)).append("\"><button class=\"btn btn-primary btn-sm\">Afficher</button></form><strong>")
            .append(EtudiantView.jourLong(t.date())).append("</strong></div><div class=\"grille-3\">");
        for (StatsService.LigneService l : t.services()) {
            sb.append("<div class=\"card service\"><h3>").append(esc(l.service().label)).append("</h3>");
            if (l.menu() == null) sb.append("<p class=\"muted\">Aucun menu</p>");
            else sb.append("<p class=\"muted\">").append(esc(l.menu().description())).append("<br>").append(l.menu().publie() ? "Publié" : "Brouillon").append("</p>");
            sb.append("<p>Réservations confirmées : <span class=\"chiffre\">").append(l.confirmees()).append("</span><br>Places restantes : <strong>").append(l.placesRestantes())
              .append("</strong><br>Total des prix : <strong>").append(Fmt.dh(l.total())).append("</strong></p></div>");
        }
        sb.append("</div><div class=\"card\"><h2>Recharges réussies de la journée</h2><p><span class=\"chiffre\">").append(t.recharges().nombre()).append("</span> recharge(s) · <strong>")
          .append(Fmt.dh(t.recharges().montant())).append("</strong></p></div><h2>Contrôle à l'entrée : réservations confirmées</h2>");
        for (StatsService.LigneService l : t.services()) {
            sb.append("<h3>").append(esc(l.service().label)).append(" (").append(l.reservations().size()).append(")</h3>");
            if (l.reservations().isEmpty()) { sb.append("<p class=\"muted\">Aucune réservation.</p>"); continue; }
            sb.append("<div class=\"tablewrap\"><table><tr><th>Nom</th><th>Prénom</th><th>Identifiant</th><th>Entrée</th></tr>");
            for (ResaLigne r : l.reservations()) sb.append("<tr><td>").append(esc(r.nom())).append("</td><td>").append(esc(r.prenom())).append("</td><td>").append(esc(r.identifiant())).append("</td><td>")
                .append(r.entreeValidee() ? Html.badge("vert", "Entré à " + r.entreeLe().toLocalTime()) : Html.badge("gris", "Pas encore")).append("</td></tr>");
            sb.append("</table></div>");
        }
        return Layout.page(c, "Tableau de bord", "dashboard", sb.toString());
    }

    // ---------- contrôle à l'entrée (QR code) ----------
    public static String controle(Ctx c, String code, ma.emi.emiam.service.ControleService.Resultat res, boolean validee) {
        StringBuilder sb = new StringBuilder("<h1>Contrôle à l'entrée</h1><div class=\"card\"><p class=\"muted\">Scannez le QR code de l'étudiant avec l'appareil photo du téléphone (la page s'ouvre ici), "
            + "ou avec une douchette, ou collez le code dans le champ.</p><form method=\"get\" action=\"/regisseur/controle\" class=\"recherche\"><input type=\"text\" name=\"code\" autofocus autocomplete=\"off\" "
            + "placeholder=\"Code ou adresse lue dans le QR\" value=\"").append(esc(code)).append("\"><button class=\"btn btn-primary btn-sm\">Vérifier</button></form></div>");
        if (res != null) {
            var e = res.etat();
            String classe = res.ok() ? "success" : (e == ma.emi.emiam.service.ControleService.Etat.DEJA_UTILISE || e == ma.emi.emiam.service.ControleService.Etat.TROP_TOT || e == ma.emi.emiam.service.ControleService.Etat.TROP_TARD ? "warn" : "error");
            String titre = res.ok() ? (validee ? "ENTRÉE VALIDÉE" : "RÉSERVATION VALIDE") : "ENTRÉE REFUSÉE";
            sb.append("<div class=\"card controle-").append(classe).append("\"><h2>").append(titre).append("</h2>").append(Html.alerte(classe, res.message()));
            ResaLigne r = res.reservation();
            if (r != null) sb.append("<p><strong>").append(esc(r.nom())).append(" ").append(esc(r.prenom())).append("</strong> (").append(esc(r.identifiant())).append(")<br>")
                .append(r.numero()).append(" · ").append(esc(r.service().label)).append(" · ").append(Fmt.date(r.date())).append(" · début ").append(r.heure()).append("<br>Prix payé : ").append(Fmt.dh(r.prix())).append("</p>");
            if (res.ok() && !validee) sb.append("<form method=\"post\" action=\"/regisseur/controle/valider\" data-once>").append(Html.csrf(c)).append("<input type=\"hidden\" name=\"code\" value=\"").append(esc(r.codeQr()))
                .append("\"><button class=\"btn btn-vert btn-bloc\" data-occupe=\"Validation...\">Valider l'entrée</button></form>");
            sb.append("</div>");
        }
        return Layout.page(c, "Contrôle à l'entrée", "controle", sb.toString());
    }

    // ---------- menus (F08, F09) ----------
    public static String menus(Ctx c, List<Menu> menus) {
        StringBuilder sb = new StringBuilder("<h1>Menus</h1><p><a class=\"btn btn-primary\" href=\"/regisseur/menus/nouveau\">Nouveau menu</a></p>");
        if (menus.isEmpty()) sb.append(Html.alerte("info", "Aucun menu."));
        else {
            sb.append("<div class=\"tablewrap\"><table><tr><th>Date</th><th>Service</th><th>Description</th><th class=\"num\">Prix</th><th class=\"num\">Réservé / places</th><th>État</th><th>Actions</th></tr>");
            for (Menu m : menus) {
                sb.append("<tr><td>").append(Fmt.date(m.date())).append("<br><small>").append(m.heureDebut()).append("</small></td><td>").append(esc(m.service().label)).append("</td><td>")
                  .append(esc(m.description())).append("</td><td class=\"num\">").append(Fmt.dh(m.prix())).append("</td><td class=\"num\">").append(m.reservees()).append(" / ").append(m.places())
                  .append("</td><td>").append(m.publie() ? Html.badge("vert", "Publié") : Html.badge("gris", "Brouillon")).append("</td><td><div class=\"actions\">")
                  .append("<a class=\"btn btn-light btn-sm\" href=\"/regisseur/menus/modifier?id=").append(m.id()).append("\">Modifier</a>");
                if (!m.publie()) sb.append("<form method=\"post\" action=\"/regisseur/menus/publier\">").append(Html.csrf(c)).append("<input type=\"hidden\" name=\"id\" value=\"").append(m.id())
                  .append("\"><button class=\"btn btn-vert btn-sm\">Publier</button></form>");
                else sb.append("<a class=\"btn btn-light btn-sm\" href=\"/regisseur/menus/retirer?id=").append(m.id()).append("\">Retirer</a>");
                sb.append("<a class=\"btn btn-light btn-sm\" href=\"/regisseur/menus/supprimer?id=").append(m.id()).append("\">Supprimer</a></div></td></tr>");
            }
            sb.append("</table></div>");
        }
        return Layout.page(c, "Menus", "menus", sb.toString());
    }

    public static String menuForm(Ctx c, Menu existant, Map<String, String> v, String erreur) {
        boolean edition = existant != null;
        StringBuilder sb = new StringBuilder("<h1>" + (edition ? "Modifier le menu" : "Nouveau menu") + "</h1>").append(err(erreur))
            .append("<div class=\"card\"><form method=\"post\" action=\"").append(edition ? "/regisseur/menus/modifier" : "/regisseur/menus/nouveau").append("\">").append(Html.csrf(c));
        if (edition) sb.append("<input type=\"hidden\" name=\"id\" value=\"").append(existant.id()).append("\"><p><strong>").append(esc(existant.service().label)).append(" · ")
            .append(Fmt.date(existant.date())).append("</strong> <small>(date et service non modifiables)</small></p>");
        else {
            sb.append("<div class=\"ligne2\">").append(Html.champ("Date", "date", "date", v.getOrDefault("date", ""), null, "required"))
              .append("<div class=\"field\"><label for=\"service\">Service</label><select id=\"service\" name=\"service\">");
            for (Service s : Service.values()) sb.append(Html.option(s.name(), s.label + " (début " + s.debutParDefaut + ")", v.getOrDefault("service", "DEJEUNER")));
            sb.append("</select></div></div>");
        }
        sb.append("<div class=\"field\"><label for=\"description\">Description (1 à 500 caractères)</label><textarea id=\"description\" name=\"description\" rows=\"3\" maxlength=\"500\" required>")
          .append(esc(v.getOrDefault("description", ""))).append("</textarea></div><div class=\"ligne2\">")
          .append(Html.champ("Prix (DH)", "prix", "text", v.getOrDefault("prix", ""), edition && existant.reservees() > 0 ? "Non modifiable : des réservations existent" : null, "inputmode=\"decimal\" required"))
          .append(Html.champ("Nombre de places", "places", "number", v.getOrDefault("places", ""), edition && existant.reservees() > 0 ? "Minimum : " + existant.reservees() + " (réservations)" : null, "min=\"1\" required"))
          .append("</div><div class=\"grille-3\">")
          .append(Html.champ("Heure de début (HH:MM)", "heure", "time", v.getOrDefault("heure", ""), null, "required"))
          .append(Html.champ("Délai de réservation (h)", "delaiReservation", "number", v.getOrDefault("delaiReservation", ""), "Vide = " + Params.integer("delai_reservation_h") + " h (défaut)", "min=\"0\""))
          .append(Html.champ("Délai d'annulation (h)", "delaiAnnulation", "number", v.getOrDefault("delaiAnnulation", ""), "Vide = " + Params.integer("delai_annulation_h") + " h (défaut)", "min=\"0\""))
          .append("</div><button class=\"btn btn-primary\">Enregistrer</button> <a class=\"btn btn-light\" href=\"/regisseur/menus\">Annuler</a></form></div>");
        return Layout.page(c, edition ? "Modifier le menu" : "Nouveau menu", "menus", sb.toString());
    }

    public static String confirmerMenu(Ctx c, Menu m, String action, String titre, String texte, String bouton) {
        return Layout.page(c, titre, "menus", "<h1>" + esc(titre) + "</h1><div class=\"card\"><p><strong>" + esc(m.service().label) + " du " + Fmt.date(m.date()) + "</strong> : "
            + esc(m.description()) + "</p>" + Html.alerte("warn", texte) + "<form method=\"post\" action=\"" + action + "\" class=\"actions\" data-once>" + Html.csrf(c)
            + "<input type=\"hidden\" name=\"id\" value=\"" + m.id() + "\"><button class=\"btn btn-danger\" data-occupe=\"Traitement...\">" + esc(bouton)
            + "</button><a class=\"btn btn-light\" href=\"/regisseur/menus\">Annuler</a></form></div>");
    }

    // ---------- étudiants (F24, F25) ----------
    public static String etudiants(Ctx c, List<Utilisateur> l, String q, int page, int total, int taille) {
        int pages = Math.max(1, (total + taille - 1) / taille);
        StringBuilder sb = new StringBuilder("<h1>Étudiants</h1><form method=\"get\" action=\"/regisseur/etudiants\" class=\"recherche\"><input type=\"search\" name=\"q\" placeholder=\"Nom, prénom, identifiant ou email\" value=\"")
            .append(esc(q)).append("\"><button class=\"btn btn-primary btn-sm\">Rechercher</button></form><p class=\"muted\">").append(total).append(" étudiant(s) · page ").append(page + 1).append(" / ").append(pages).append("</p>");
        sb.append("<div class=\"tablewrap\"><table><tr><th>Nom</th><th>Prénom</th><th>Email</th><th>Identifiant</th><th class=\"num\">Solde</th><th></th></tr>");
        for (Utilisateur u : l) sb.append("<tr><td>").append(esc(u.nom())).append("</td><td>").append(esc(u.prenom())).append("</td><td>").append(esc(u.email())).append("</td><td>").append(esc(u.identifiant()))
            .append("</td><td class=\"num\">").append(Fmt.dh(u.solde())).append("</td><td><div class=\"actions\"><a class=\"btn btn-light btn-sm\" href=\"/regisseur/etudiants/historique?id=").append(u.id())
            .append("\">Historique</a><a class=\"btn btn-light btn-sm\" href=\"/regisseur/ajustement?id=").append(u.id()).append("\">Ajuster</a></div></td></tr>");
        sb.append("</table></div><div class=\"actions\">");
        if (page > 0) sb.append("<a class=\"btn btn-light btn-sm\" href=\"/regisseur/etudiants?q=").append(java.net.URLEncoder.encode(q, java.nio.charset.StandardCharsets.UTF_8)).append("&page=").append(page - 1).append("\">← Page précédente</a>");
        if (page + 1 < pages) sb.append("<a class=\"btn btn-light btn-sm\" href=\"/regisseur/etudiants?q=").append(java.net.URLEncoder.encode(q, java.nio.charset.StandardCharsets.UTF_8)).append("&page=").append(page + 1).append("\">Page suivante →</a>");
        sb.append("</div>");
        return Layout.page(c, "Étudiants", "etudiants", sb.toString());
    }

    public static String historiqueEtudiant(Ctx c, Utilisateur u, List<LigneHistorique> l) {
        StringBuilder sb = new StringBuilder("<h1>Historique de ").append(esc(u.nomComplet())).append("</h1><p class=\"muted\">").append(esc(u.identifiant())).append(" · solde ").append(Fmt.dh(u.solde()))
            .append(" · lecture seule</p><p><a href=\"/regisseur/etudiants\">← Retour à la liste</a></p>");
        if (l.isEmpty()) sb.append(Html.alerte("info", "Aucune opération."));
        else {
            sb.append("<div class=\"tablewrap\"><table><tr><th>Date et heure</th><th>Type</th><th>Description</th><th class=\"num\">Montant</th><th class=\"num\">Solde après</th><th>Statut</th></tr>");
            for (LigneHistorique x : l) sb.append("<tr><td>").append(Fmt.dateHeure(x.date())).append("</td><td>").append(esc(x.type())).append("</td><td>").append(esc(x.description())).append("</td><td class=\"num ")
                .append(x.montant().signum() >= 0 ? "plus" : "moins").append("\">").append(Fmt.signe(x.montant())).append("</td><td class=\"num\">").append(x.soldeApres() == null ? "—" : Fmt.dh(x.soldeApres()))
                .append("</td><td>").append(Html.badge(EtudiantView.classeStatut(x.statut()), x.statut())).append("</td></tr>");
            sb.append("</table></div>");
        }
        return Layout.page(c, "Historique étudiant", "etudiants", sb.toString());
    }

    public static String ajustement(Ctx c, Utilisateur e, Map<String, String> v, String erreur) {
        String sens = v.getOrDefault("sens", "ajout");
        return Layout.page(c, "Ajuster un solde", "etudiants", "<h1>Ajuster le solde</h1>" + err(erreur) + "<div class=\"card\"><p><strong>" + esc(e.nomComplet()) + "</strong> (" + esc(e.identifiant())
            + ") · solde actuel : <strong>" + Fmt.dh(e.solde()) + "</strong></p><p class=\"muted\">Exemple : une recharge faite en espèces. L'opération garde votre nom et le motif, visibles par l'étudiant.</p>"
            + "<form method=\"post\" action=\"/regisseur/ajustement\">" + Html.csrf(c) + "<input type=\"hidden\" name=\"id\" value=\"" + e.id() + "\"><input type=\"hidden\" name=\"etape\" value=\"verifier\">"
            + "<div class=\"field\"><label for=\"sens\">Opération</label><select id=\"sens\" name=\"sens\">" + Html.option("ajout", "Ajouter de l'argent", sens) + Html.option("retrait", "Retirer de l'argent", sens) + "</select></div>"
            + Html.champ("Montant (DH)", "montant", "text", v.getOrDefault("montant", ""), "Solde maximum : " + Fmt.montant(Params.dec("solde_max")) + " DH", "inputmode=\"decimal\" required")
            + Html.champ("Motif (obligatoire)", "motif", "text", v.getOrDefault("motif", ""), null, "required maxlength=\"150\"")
            + "<button class=\"btn btn-primary\">Continuer</button> <a class=\"btn btn-light\" href=\"/regisseur/etudiants\">Annuler</a></form></div>");
    }

    public static String ajustementConfirmation(Ctx c, Utilisateur e, boolean ajout, BigDecimal montant, String motif) {
        BigDecimal apres = ajout ? e.solde().add(montant) : e.solde().subtract(montant);
        return Layout.page(c, "Confirmer l'ajustement", "etudiants", "<h1>Confirmer l'ajustement</h1><div class=\"card\"><p>" + (ajout ? "Ajouter" : "Retirer") + " <strong>" + Fmt.dh(montant) + "</strong> "
            + (ajout ? "au solde de " : "du solde de ") + "<strong>" + esc(e.nomComplet()) + "</strong>.</p><p>Motif : « " + esc(motif) + " »<br>Solde : " + Fmt.dh(e.solde()) + " → <strong>" + Fmt.dh(apres) + "</strong></p>"
            + "<form method=\"post\" action=\"/regisseur/ajustement\" class=\"actions\" data-once>" + Html.csrf(c) + "<input type=\"hidden\" name=\"id\" value=\"" + e.id() + "\"><input type=\"hidden\" name=\"etape\" value=\"valider\">"
            + "<input type=\"hidden\" name=\"sens\" value=\"" + (ajout ? "ajout" : "retrait") + "\"><input type=\"hidden\" name=\"montant\" value=\"" + esc(montant.toPlainString()) + "\"><input type=\"hidden\" name=\"motif\" value=\"" + esc(motif) + "\">"
            + "<button class=\"btn btn-vert\" data-occupe=\"Enregistrement...\">Confirmer l'ajustement</button><a class=\"btn btn-light\" href=\"/regisseur/etudiants\">Annuler</a></form></div>");
    }

    // ---------- export (F31) ----------
    public static String export(Ctx c, String type, String du, String au) {
        return Layout.page(c, "Exports", "export", "<h1>Exporter les données</h1><div class=\"card\"><form method=\"get\" action=\"/regisseur/export/fichier\"><div class=\"field\"><label for=\"type\">Données</label><select id=\"type\" name=\"type\">"
            + Html.option("reservations", "Réservations (date, service, nom, prénom, identifiant, prix, statut)", type) + Html.option("recharges", "Recharges (date et heure, nom, prénom, identifiant, montant, statut)", type)
            + "</select></div><div class=\"ligne2\">" + Html.champ("Du", "du", "date", du, null, "required") + Html.champ("Au", "au", "date", au, null, "required") + "</div>"
            + "<div class=\"field\"><label for=\"format\">Format</label><select id=\"format\" name=\"format\"><option value=\"xlsx\">Excel (.xlsx)</option><option value=\"pdf\">PDF</option></select></div>"
            + "<button class=\"btn btn-primary\">Télécharger</button></form></div>");
    }

    // ---------- paramètres (régisseur ou administrateur) ----------
    public static String parametres(Ctx c, Role role, String erreur, String succes) {
        String action = role == Role.ADMINISTRATEUR ? "/admin/parametres" : "/regisseur/parametres";
        StringBuilder sb = new StringBuilder("<h1>Paramètres</h1><p class=\"muted\">Ces valeurs ne sont pas écrites dans le code : elles s'appliquent immédiatement.</p>")
            .append(err(erreur)).append(succes == null ? "" : Html.alerte("success", succes)).append("<div class=\"card\"><form method=\"post\" action=\"").append(action).append("\">").append(Html.csrf(c));
        for (Params.Def d : Params.DEFS) {
            if (d.editeur() != role) continue;
            sb.append(Html.champ(d.label(), d.cle(), "text", Params.str(d.cle()), null, d.type() == Params.Type.TEXT ? "" : "required"));
        }
        sb.append("<button class=\"btn btn-primary\">Enregistrer</button></form></div>");
        return Layout.page(c, "Paramètres", "parametres", sb.toString());
    }

    // ---------- administration ----------
    public static String utilisateurs(Ctx c, List<Utilisateur> l, String q, int page, int total, int taille, String erreur) {
        int pages = Math.max(1, (total + taille - 1) / taille);
        StringBuilder sb = new StringBuilder("<h1>Comptes et rôles</h1>").append(err(erreur));
        sb.append("<div class=\"card\"><h2>Créer un compte régisseur</h2><form method=\"post\" action=\"/admin/utilisateurs/creer\">").append(Html.csrf(c)).append("<div class=\"ligne2\">")
          .append(Html.champ("Nom", "nom", "text", "", null, "required")).append(Html.champ("Prénom", "prenom", "text", "", null, "required")).append("</div><div class=\"ligne2\">")
          .append(Html.champ("Email", "email", "email", "", null, "required")).append(Html.champ("Identifiant", "identifiant", "text", "", null, "required")).append("</div>")
          .append(Html.champ("Mot de passe initial", "mdp", "password", "", "8 caractères minimum, dont une lettre et un chiffre", "required autocomplete=\"new-password\""))
          .append("<button class=\"btn btn-primary\">Créer le compte</button></form></div>");
        sb.append("<form method=\"get\" action=\"/admin/utilisateurs\" class=\"recherche\"><input type=\"search\" name=\"q\" placeholder=\"Rechercher\" value=\"").append(esc(q)).append("\"><button class=\"btn btn-primary btn-sm\">Rechercher</button></form>")
          .append("<p class=\"muted\">").append(total).append(" compte(s) · page ").append(page + 1).append(" / ").append(pages).append("</p><div class=\"tablewrap\"><table><tr><th>Nom</th><th>Email</th><th>Rôle</th><th>État</th><th class=\"num\">Solde</th><th>Actions</th></tr>");
        for (Utilisateur u : l) {
            sb.append("<tr><td>").append(esc(u.nomComplet())).append("<br><small>").append(esc(u.identifiant())).append("</small></td><td>").append(esc(u.email())).append("</td><td>")
              .append("<form method=\"post\" action=\"/admin/utilisateurs/role\" class=\"actions\">").append(Html.csrf(c)).append("<input type=\"hidden\" name=\"id\" value=\"").append(u.id()).append("\"><select name=\"role\" aria-label=\"Rôle\">");
            for (Role r : Role.values()) sb.append(Html.option(r.name(), r.label, u.role().name()));
            sb.append("</select><button class=\"btn btn-light btn-sm\">Changer</button></form></td><td>").append(u.actif() ? Html.badge("vert", "Actif") : Html.badge("rouge", "Désactivé"))
              .append(u.confirme() ? "" : " " + Html.badge("orange", "Non confirmé")).append("</td><td class=\"num\">").append(Fmt.dh(u.solde())).append("</td><td><div class=\"actions\">")
              .append("<form method=\"post\" action=\"/admin/utilisateurs/actif\">").append(Html.csrf(c)).append("<input type=\"hidden\" name=\"id\" value=\"").append(u.id()).append("\"><input type=\"hidden\" name=\"actif\" value=\"")
              .append(u.actif() ? "0" : "1").append("\"><button class=\"btn btn-light btn-sm\"").append(u.actif() ? " data-x=\"\"" : "").append(">").append(u.actif() ? "Désactiver" : "Réactiver").append("</button></form>")
              .append("<form method=\"post\" action=\"/admin/utilisateurs/anonymiser\" data-confirm=\"Anonymiser ce compte ? Le nom et l'email seront effacés ; l'historique financier est conservé.\">").append(Html.csrf(c))
              .append("<input type=\"hidden\" name=\"id\" value=\"").append(u.id()).append("\"><button class=\"btn btn-light btn-sm\">Anonymiser</button></form></div></td></tr>");
        }
        sb.append("</table></div><div class=\"actions\">");
        String qe = java.net.URLEncoder.encode(q, java.nio.charset.StandardCharsets.UTF_8);
        if (page > 0) sb.append("<a class=\"btn btn-light btn-sm\" href=\"/admin/utilisateurs?q=").append(qe).append("&page=").append(page - 1).append("\">← Précédent</a>");
        if (page + 1 < pages) sb.append("<a class=\"btn btn-light btn-sm\" href=\"/admin/utilisateurs?q=").append(qe).append("&page=").append(page + 1).append("\">Suivant →</a>");
        sb.append("</div>");
        return Layout.page(c, "Comptes", "comptes", sb.toString());
    }

    public static String journal(Ctx c, List<MiscRepository.Entree> l) {
        StringBuilder sb = new StringBuilder("<h1>Journal des actions</h1><p class=\"muted\">Connexions, recharges, réservations, annulations, ajustements, changements de rôle (200 dernières entrées).</p><div class=\"tablewrap\"><table><tr><th>Date et heure</th><th>Auteur</th><th>Événement</th><th>Détails</th></tr>");
        for (var e : l) sb.append("<tr><td>").append(Fmt.dateHeure(e.date())).append("</td><td>").append(esc(e.auteur())).append("</td><td>").append(esc(e.evenement())).append("</td><td>").append(esc(e.details())).append("</td></tr>");
        return Layout.page(c, "Journal", "journal", sb.append("</table></div>").toString());
    }

    public static String verification(Ctx c, List<TransactionRepository.Ecart> ecarts, boolean h2) {
        StringBuilder sb = new StringBuilder("<h1>Vérification des soldes</h1><p class=\"muted\">Le solde de chaque compte doit être égal au total de ses opérations (aucun écart toléré).</p>");
        if (ecarts.isEmpty()) sb.append(Html.alerte("success", "0 écart : tous les soldes correspondent au total des opérations."));
        else {
            sb.append(Html.alerte("error", ecarts.size() + " compte(s) avec un écart :")).append("<div class=\"tablewrap\"><table><tr><th>Identifiant</th><th class=\"num\">Solde</th><th class=\"num\">Total des opérations</th></tr>");
            for (var e : ecarts) sb.append("<tr><td>").append(esc(e.identifiant())).append("</td><td class=\"num\">").append(Fmt.dh(e.solde())).append("</td><td class=\"num\">").append(Fmt.dh(e.somme())).append("</td></tr>");
            sb.append("</table></div>");
        }
        sb.append("<h2>Sauvegarde de la base</h2><p class=\"muted\">Une sauvegarde automatique est faite chaque jour (H2). ").append(h2 ? "" : "Avec MySQL/PostgreSQL, utilisez mysqldump / pg_dump (voir README). ")
          .append("</p><form method=\"post\" action=\"/admin/sauvegarde\">").append(Html.csrf(c)).append("<button class=\"btn btn-primary\">Sauvegarder maintenant</button></form>");
        return Layout.page(c, "Vérification", "verification", sb.toString());
    }
}
