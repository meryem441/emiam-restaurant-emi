package ma.emi.emiam.service;

import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.DataException;
import ma.emi.emiam.repository.MiscRepository;
import ma.emi.emiam.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

/** F01 inscription, F02 connexion/blocage, F20 réinitialisation du mot de passe. */
public final class AuthService {
    private AuthService() {}

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    public static final String REGLE_MDP = "8 caractères minimum, dont une lettre et un chiffre";
    private static final PasswordHasher.Hache FAUX = PasswordHasher.hacher("faux-mot-de-passe-1");

    public static boolean mdpValide(String mdp) {
        if (mdp == null || mdp.length() < 8) return false;
        boolean lettre = false, chiffre = false;
        for (char ch : mdp.toCharArray()) {
            if (Character.isLetter(ch)) lettre = true;
            if (Character.isDigit(ch)) chiffre = true;
        }
        return lettre && chiffre;
    }

    public static String normaliserEmail(String e) { return e == null ? "" : e.trim().toLowerCase(); }

    private static void verifierEmailEcole(String email) {
        if (!EMAIL.matcher(email).matches()) throw new BusinessException("Adresse email invalide");
        String dom = Params.str("domaine_email");
        if (!dom.isBlank() && !(email.endsWith("@" + dom) || email.endsWith("." + dom)))
            throw new BusinessException("Utilisez votre email de l'école (@" + dom + ")");
    }

    /** F01 : crée un compte étudiant (solde 0,00 DH). Retourne true si une confirmation par email est nécessaire. */
    public static boolean inscrire(String nom, String prenom, String emailSaisi, String identifiantSaisi, String mdp) {
        String email = normaliserEmail(emailSaisi);
        String identifiant = identifiantSaisi == null ? "" : identifiantSaisi.trim().toUpperCase();
        if (isBlank(nom) || isBlank(prenom) || email.isEmpty() || identifiant.isEmpty() || isBlank(mdp))
            throw new BusinessException("Veuillez remplir tous les champs");
        if (nom.trim().length() > 100 || prenom.trim().length() > 100 || identifiant.length() > 40 || email.length() > 190)
            throw new BusinessException("Un des champs est trop long");
        verifierEmailEcole(email);
        if (!mdpValide(mdp)) throw new BusinessException(REGLE_MDP);
        boolean confirmation = Params.bool("confirmation_email");
        PasswordHasher.Hache h = PasswordHasher.hacher(mdp);
        String jeton = PasswordHasher.jetonAleatoire();
        try {
            Utilisateur u = Database.get().tx(c -> {
                if (UserRepository.emailExiste(c, email)) throw new BusinessException("Cet email est déjà utilisé");
                if (UserRepository.identifiantExiste(c, identifiant)) throw new BusinessException("Cet identifiant est déjà utilisé");
                long id = UserRepository.creer(c, nom.trim(), prenom.trim(), email, identifiant, h.hash(), h.sel(), Role.ETUDIANT, !confirmation, Maroc.now());
                if (confirmation)
                    MiscRepository.jeton(c, id, "CONFIRM", PasswordHasher.sha256(jeton), Maroc.now().plusHours(48));
                return UserRepository.parId(c, id);
            });
            Journal.log(u.nomComplet(), "INSCRIPTION", u.email());
            if (confirmation) EmailService.confirmationCompte(u, jeton);
            return confirmation;
        } catch (DataException e) {
            if (e.doublon()) throw new BusinessException("Cet email ou cet identifiant est déjà utilisé");
            throw e;
        }
    }

    public static boolean confirmer(String jeton) {
        if (jeton == null || jeton.isBlank()) return false;
        return Database.get().tx(c -> {
            Long id = MiscRepository.consommerJeton(c, "CONFIRM", PasswordHasher.sha256(jeton.trim()), Maroc.now());
            if (id == null) return false;
            UserRepository.confirmer(c, id);
            return true;
        });
    }

    private static BusinessException generique() { return new BusinessException("Email ou mot de passe incorrect"); }

    /** F02 : le message d'échec ne dit jamais si c'est l'email ou le mot de passe qui est faux. */
    public static Utilisateur connecter(String emailSaisi, String mdp) {
        String email = normaliserEmail(emailSaisi);
        if (email.isEmpty() || mdp == null || mdp.isEmpty()) throw new BusinessException("Veuillez remplir tous les champs");
        UserRepository.Creds cr = Database.get().tx(c -> UserRepository.creds(c, email));
        if (cr == null) {
            PasswordHasher.verifier(mdp, FAUX.hash(), FAUX.sel());   // même durée de traitement qu'un vrai compte
            Journal.log(email, "CONNEXION_ECHEC", "compte inconnu");
            throw generique();
        }
        LocalDateTime now = Maroc.now();
        int minutes = Params.integer("blocage_minutes");
        if (cr.bloqueJusqua() != null && cr.bloqueJusqua().isAfter(now))
            throw new BusinessException("Compte bloqué pendant " + minutes + " minutes après plusieurs échecs");
        boolean ok = PasswordHasher.verifier(mdp, cr.hash(), cr.sel());
        if (!ok) {
            boolean bloque = Database.get().tx(c -> {
                UserRepository.verrouiller(c, cr.user().id());
                UserRepository.Creds frais = UserRepository.credsParId(c, cr.user().id());
                int echecs = frais.echecs() + 1;
                if (echecs >= Params.integer("echecs_blocage")) {
                    UserRepository.majEchecs(c, cr.user().id(), 0, now.plusMinutes(minutes));
                    return true;
                }
                UserRepository.majEchecs(c, cr.user().id(), echecs, null);
                return false;
            });
            Journal.log(email, "CONNEXION_ECHEC", bloque ? "compte bloqué" : "mot de passe incorrect");
            if (bloque) throw new BusinessException("Compte bloqué pendant " + minutes + " minutes après plusieurs échecs");
            throw generique();
        }
        if (cr.echecs() > 0 || cr.bloqueJusqua() != null)
            Database.get().tx(c -> { UserRepository.majEchecs(c, cr.user().id(), 0, null); return null; });
        if (!cr.user().actif()) throw new BusinessException("Ce compte est désactivé. Contactez l'administration.");
        if (!cr.user().confirme())
            throw new BusinessException("Confirmez d'abord votre email : un lien vous a été envoyé à l'inscription.");
        Journal.log(cr.user().nomComplet(), "CONNEXION", cr.user().role().name());
        return cr.user();
    }

    /** F20 : le message est le même que l'email existe ou non. */
    public static void demanderReinitialisation(String emailSaisi) {
        String email = normaliserEmail(emailSaisi);
        if (email.isEmpty()) throw new BusinessException("Veuillez saisir votre email");
        String jeton = PasswordHasher.jetonAleatoire();
        Utilisateur u = Database.get().tx(c -> {
            Utilisateur x = UserRepository.parEmail(c, email);
            if (x == null || !x.actif() || !x.confirme()) return null;
            MiscRepository.jeton(c, x.id(), "RESET", PasswordHasher.sha256(jeton), Maroc.now().plusMinutes(Params.integer("validite_reset_minutes")));
            return x;
        });
        if (u != null) {
            Journal.log(u.nomComplet(), "RESET_DEMANDE", u.email());
            EmailService.reinitialisation(u, jeton);
        }
    }

    public static boolean jetonResetValide(String jeton) {
        if (jeton == null || jeton.isBlank()) return false;
        return Database.get().tx(c -> MiscRepository.jetonValide(c, "RESET", PasswordHasher.sha256(jeton.trim()), Maroc.now()));
    }

    /** Retourne l'identifiant de l'utilisateur : l'appelant ferme toutes ses sessions. */
    public static long reinitialiser(String jeton, String mdp) {
        if (!jetonResetValide(jeton)) throw new BusinessException("Ce lien est invalide, expiré ou déjà utilisé");
        if (!mdpValide(mdp)) throw new BusinessException(REGLE_MDP);
        PasswordHasher.Hache h = PasswordHasher.hacher(mdp);
        Long id = Database.get().tx(c -> {
            Long uid = MiscRepository.consommerJeton(c, "RESET", PasswordHasher.sha256(jeton.trim()), Maroc.now());
            if (uid == null) return null;
            UserRepository.majMotDePasse(c, uid, h.hash(), h.sel());
            return uid;
        });
        if (id == null) throw new BusinessException("Ce lien est invalide, expiré ou déjà utilisé");
        Journal.log("utilisateur " + id, "RESET_EFFECTUE", "mot de passe changé");
        return id;
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
