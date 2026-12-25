package ma.emi.emiam.controller;

import ma.emi.emiam.Config;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MiscRepository;
import ma.emi.emiam.service.AuthService;
import ma.emi.emiam.service.BalanceService;
import ma.emi.emiam.service.BusinessException;
import ma.emi.emiam.service.ProfileService;
import ma.emi.emiam.view.AuthView;

import java.util.HashMap;
import java.util.Map;

import static ma.emi.emiam.controller.Router.Acces.CONNECTE;
import static ma.emi.emiam.controller.Router.Acces.PUBLIC;

/** Inscription, connexion, déconnexion, confirmation d'email, mot de passe oublié, profil. */
public final class AuthController {
    private AuthController() {}

    static String accueil(Utilisateur u) {
        return switch (u.role()) {
            case ETUDIANT -> "/solde";
            case REGISSEUR -> "/regisseur/tableau-de-bord";
            case ADMINISTRATEUR -> "/admin/utilisateurs";
        };
    }

    public static void register(Router r) {
        r.get("/", PUBLIC, c -> c.redirect(c.user != null ? accueil(c.user) : "/connexion"));
        r.get("/sante", PUBLIC, c -> c.html(200, "ok"));

        r.get("/connexion", PUBLIC, c -> {
            if (c.user != null) { c.redirect(accueil(c.user)); return; }
            c.html(200, AuthView.connexion(c, "", null));
        });
        r.post("/connexion", PUBLIC, c -> {
            String email = c.f("email");
            try {
                Utilisateur u = AuthService.connecter(email, c.raw("mdp"));
                c.session = SessionStore.ouvrir(c.session, u.id());
                Router.poserCookie(c, c.session.id);
                c.redirect(accueil(u));
            } catch (BusinessException e) {
                c.html(200, AuthView.connexion(c, email, e.getMessage()));
            }
        });

        r.post("/deconnexion", CONNECTE, c -> {
            SessionStore.supprimer(c.session);
            Session s = SessionStore.creer();
            Router.poserCookie(c, s.id);
            c.session = s;
            c.redirect("/connexion");
        });

        r.get("/inscription", PUBLIC, c -> c.html(200, AuthView.inscription(c, new HashMap<>(), null)));
        r.post("/inscription", PUBLIC, c -> {
            Map<String, String> v = new HashMap<>();
            for (String k : new String[]{"nom", "prenom", "email", "identifiant"}) v.put(k, c.f(k));
            try {
                boolean confirmation = AuthService.inscrire(v.get("nom"), v.get("prenom"), v.get("email"), v.get("identifiant"), c.raw("mdp"));
                c.flash("success", confirmation
                    ? "Compte créé. Un email de confirmation vous a été envoyé : cliquez sur le lien, puis connectez-vous."
                    : "Compte créé. Vous pouvez maintenant vous connecter");
                c.redirect("/connexion");
            } catch (BusinessException e) {
                c.html(200, AuthView.inscription(c, v, e.getMessage()));
            }
        });

        r.get("/confirmer", PUBLIC, c -> {
            if (AuthService.confirmer(c.q("token"))) c.redirect("/connexion?confirme=1");
            else {
                c.flash("error", "Ce lien de confirmation est invalide, expiré ou déjà utilisé.");
                c.redirect("/connexion");
            }
        });

        r.get("/mot-de-passe-oublie", PUBLIC, c -> c.html(200, AuthView.oublie(c, null, false)));
        r.post("/mot-de-passe-oublie", PUBLIC, c -> {
            try {
                AuthService.demanderReinitialisation(c.f("email"));
                c.html(200, AuthView.oublie(c, null, true));
            } catch (BusinessException e) {
                c.html(200, AuthView.oublie(c, e.getMessage(), false));
            }
        });
        r.get("/reinitialiser", PUBLIC, c -> c.html(200, AuthView.reinitialisation(c, c.q("token"), AuthService.jetonResetValide(c.q("token")), null)));
        r.post("/reinitialiser", PUBLIC, c -> {
            String jeton = c.f("token");
            try {
                long uid = AuthService.reinitialiser(jeton, c.raw("mdp"));
                SessionStore.fermerSessionsDe(uid);   // toutes les sessions du compte sont fermées
                c.redirect("/connexion?reinit=1");
            } catch (BusinessException e) {
                c.html(200, AuthView.reinitialisation(c, jeton, AuthService.jetonResetValide(jeton), e.getMessage()));
            }
        });

        r.get("/profil", CONNECTE, c -> c.html(200, AuthView.profil(c, BalanceService.utilisateur(c.user.id()), null)));
        r.post("/profil", CONNECTE, c -> {
            try {
                ProfileService.modifier(c.user.id(), c.f("nom"), c.f("prenom"), "1".equals(c.f("alertes")), c.raw("ancien"), c.raw("nouveau"));
                c.flash("success", "Profil enregistré");
                c.redirect("/profil");
            } catch (BusinessException e) {
                c.html(200, AuthView.profil(c, BalanceService.utilisateur(c.user.id()), e.getMessage()));
            }
        });

        if (Config.getBool("app.dev.emails", true)) {
            r.get("/dev/emails", PUBLIC, c -> c.html(200, AuthView.emails(c, Database.get().tx(cn -> MiscRepository.mails(cn, 60)))));
        }
    }
}
