package ma.emi.emiam.view;

import ma.emi.emiam.controller.Ctx;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.service.AuthService;

import java.util.List;
import java.util.Map;

import static ma.emi.emiam.view.Html.esc;

public final class AuthView {
    private AuthView() {}

    private static String err(String e) { return e == null || e.isEmpty() ? "" : Html.alerte("error", e); }

    public static String connexion(Ctx c, String email, String erreur) {
        String info = "";
        if (c.q("expiree").equals("1")) info = Html.alerte("warn", "Session expirée : vous avez été déconnecté après une période d'inactivité. Reconnectez-vous.");
        if (c.q("confirme").equals("1")) info = Html.alerte("success", "Email confirmé. Vous pouvez maintenant vous connecter.");
        if (c.q("reinit").equals("1")) info = Html.alerte("success", "Mot de passe modifié. Connectez-vous avec le nouveau mot de passe.");
        return Layout.auth(c, "Connexion", "<p class=\"muted\">Espace étudiant</p><h1>Connexion</h1>" + info + err(erreur)
            + "<form method=\"post\" action=\"/connexion\">" + Html.csrf(c)
            + Html.champ("Email", "email", "email", email, null, "required autocomplete=\"username\" autofocus")
            + Html.champ("Mot de passe", "mdp", "password", "", null, "required autocomplete=\"current-password\"")
            + "<button class=\"btn btn-primary btn-bloc\">Se connecter</button></form>"
            + "<p>Pas encore de compte ? <a href=\"/inscription\">Créer un compte</a><br><a href=\"/mot-de-passe-oublie\">Mot de passe oublié ?</a></p>");
    }

    public static String inscription(Ctx c, Map<String, String> v, String erreur) {
        return Layout.auth(c, "Créer un compte", "<p class=\"muted\">Espace étudiant</p><h1>Créer un compte</h1>"
            + "<p class=\"muted\">Utilisez votre email de l'école. Vous recevrez un lien de confirmation.</p>" + err(erreur)
            + "<form method=\"post\" action=\"/inscription\">" + Html.csrf(c)
            + "<div class=\"ligne2\">" + Html.champ("Nom", "nom", "text", v.getOrDefault("nom", ""), null, "required maxlength=\"100\"")
            + Html.champ("Prénom", "prenom", "text", v.getOrDefault("prenom", ""), null, "required maxlength=\"100\"") + "</div>"
            + Html.champ("Email de l'école", "email", "email", v.getOrDefault("email", ""), null, "required autocomplete=\"username\"")
            + Html.champ("Identifiant étudiant", "identifiant", "text", v.getOrDefault("identifiant", ""), "Numéro d'étudiant ou de carte du restaurant", "required maxlength=\"40\"")
            + Html.champ("Mot de passe", "mdp", "password", "", "Aide : " + AuthService.REGLE_MDP, "required autocomplete=\"new-password\"")
            + "<button class=\"btn btn-primary btn-bloc\">Créer mon compte</button></form>"
            + "<p>Déjà un compte ? <a href=\"/connexion\">Se connecter</a></p>");
    }

    public static String oublie(Ctx c, String erreur, boolean envoye) {
        return Layout.auth(c, "Mot de passe oublié", "<h1>Mot de passe oublié</h1>"
            + (envoye ? Html.alerte("success", "Si cette adresse correspond à un compte, un email contenant un lien de réinitialisation vient d'être envoyé.") : "")
            + err(erreur) + "<form method=\"post\" action=\"/mot-de-passe-oublie\">" + Html.csrf(c)
            + Html.champ("Email", "email", "email", "", null, "required") + "<button class=\"btn btn-primary btn-bloc\">Envoyer le lien</button></form>"
            + "<p><a href=\"/connexion\">Retour à la connexion</a></p>");
    }

    public static String reinitialisation(Ctx c, String jeton, boolean valide, String erreur) {
        if (!valide) return Layout.auth(c, "Réinitialisation", "<h1>Réinitialisation</h1>" + Html.alerte("error", "Ce lien est invalide, expiré ou déjà utilisé.")
            + "<p><a href=\"/mot-de-passe-oublie\">Demander un nouveau lien</a></p>");
        return Layout.auth(c, "Nouveau mot de passe", "<h1>Nouveau mot de passe</h1>" + err(erreur)
            + "<form method=\"post\" action=\"/reinitialiser\">" + Html.csrf(c) + "<input type=\"hidden\" name=\"token\" value=\"" + esc(jeton) + "\">"
            + Html.champ("Nouveau mot de passe", "mdp", "password", "", "Aide : " + AuthService.REGLE_MDP, "required autocomplete=\"new-password\"")
            + "<button class=\"btn btn-primary btn-bloc\">Enregistrer</button></form>");
    }

    public static String profil(Ctx c, Utilisateur u, String erreur) {
        return Layout.page(c, "Mon profil", "profil", "<h1>Mon profil</h1>" + err(erreur) + "<div class=\"card\"><form method=\"post\" action=\"/profil\">" + Html.csrf(c)
            + "<div class=\"ligne2\">" + Html.champ("Nom", "nom", "text", u.nom(), null, "required maxlength=\"100\"")
            + Html.champ("Prénom", "prenom", "text", u.prenom(), null, "required maxlength=\"100\"") + "</div>"
            + Html.champ("Email (non modifiable)", "email_ro", "email", u.email(), null, "readonly disabled")
            + Html.champ("Identifiant (non modifiable)", "id_ro", "text", u.identifiant(), null, "readonly disabled")
            + "<h2>Changer de mot de passe</h2><p class=\"muted\">Laissez vide pour ne pas le changer.</p>"
            + Html.champ("Ancien mot de passe", "ancien", "password", "", null, "autocomplete=\"current-password\"")
            + Html.champ("Nouveau mot de passe", "nouveau", "password", "", AuthService.REGLE_MDP, "autocomplete=\"new-password\"")
            + "<div class=\"field\"><label><input type=\"checkbox\" name=\"alertes\" value=\"1\"" + (u.alertesEmail() ? " checked" : "")
            + "> Recevoir les alertes de solde faible par email</label></div>"
            + "<button class=\"btn btn-primary\">Enregistrer</button></form></div>");
    }

    public static String emails(Ctx c, List<ma.emi.emiam.repository.MiscRepository.Mail> mails) {
        StringBuilder sb = new StringBuilder("<h1>Emails capturés (outil de développement)</h1>"
            + "<p class=\"muted\">Aucun email n'est envoyé à de vrais étudiants : les messages sont enregistrés ici pour la démonstration "
            + "(lien de confirmation du compte, réinitialisation du mot de passe, confirmations de réservation, alertes de solde). À désactiver en production (app.dev.emails=false).</p>");
        if (mails.isEmpty()) sb.append(Html.alerte("info", "Aucun email pour le moment."));
        for (var m : mails) {
            String corps = esc(m.corps()).replaceAll("(https?://[^\\s<]+)", "<a href=\"$1\">$1</a>");
            sb.append("<div class=\"card\"><strong>").append(esc(m.sujet())).append("</strong><br><small>À : ").append(esc(m.destinataire())).append(" · ")
              .append(ma.emi.emiam.Fmt.dateHeure(m.date())).append("</small><pre class=\"mail\">").append(corps).append("</pre></div>");
        }
        String page = sb.toString();
        return c.user != null ? Layout.page(c, "Emails capturés", "", page) : Layout.auth(c, "Emails capturés", page);
    }
}
