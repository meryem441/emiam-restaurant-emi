package ma.emi.emiam.service;

import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.DataException;
import ma.emi.emiam.repository.TransactionRepository;
import ma.emi.emiam.repository.UserRepository;

import java.util.List;

/** F03 : rôles et comptes (administrateur uniquement). NF14 : vérification des soldes. NF16 : anonymisation sur demande. */
public final class AdminService {
    private AdminService() {}

    private static final String DERNIER = "Le dernier administrateur ne peut pas être désactivé ni changer de rôle";

    private static void protegerDernierAdmin(java.sql.Connection c, Utilisateur cible) throws java.sql.SQLException {
        if (cible.role() == Role.ADMINISTRATEUR && cible.actif() && UserRepository.compterAdminsActifs(c) <= 1) throw new BusinessException(DERNIER);
    }

    public static void creerRegisseur(String auteur, String nom, String prenom, String email, String identifiant, String mdp) {
        String e = AuthService.normaliserEmail(email);
        String id = identifiant == null ? "" : identifiant.trim().toUpperCase();
        if (nom == null || nom.isBlank() || prenom == null || prenom.isBlank() || e.isEmpty() || id.isEmpty() || mdp == null || mdp.isEmpty())
            throw new BusinessException("Veuillez remplir tous les champs");
        if (!e.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) throw new BusinessException("Adresse email invalide");
        if (!AuthService.mdpValide(mdp)) throw new BusinessException(AuthService.REGLE_MDP);
        PasswordHasher.Hache h = PasswordHasher.hacher(mdp);
        try {
            Database.get().tx(c -> {
                if (UserRepository.emailExiste(c, e)) throw new BusinessException("Cet email est déjà utilisé");
                if (UserRepository.identifiantExiste(c, id)) throw new BusinessException("Cet identifiant est déjà utilisé");
                UserRepository.creer(c, nom.trim(), prenom.trim(), e, id, h.hash(), h.sel(), Role.REGISSEUR, true, Maroc.now());
                return null;
            });
        } catch (DataException ex) {
            if (ex.doublon()) throw new BusinessException("Cet email ou cet identifiant est déjà utilisé");
            throw ex;
        }
        Journal.log(auteur, "COMPTE_REGISSEUR_CREE", e);
    }

    public static void changerRole(String auteur, long id, Role role) {
        Utilisateur cible = Database.get().tx(c -> {
            Utilisateur u = UserRepository.verrouiller(c, id);
            if (u == null) throw new BusinessException("Compte introuvable");
            if (u.role() != role) {
                protegerDernierAdmin(c, u);
                UserRepository.majRole(c, id, role);
            }
            return u;
        });
        Journal.log(auteur, "ROLE_CHANGE", cible.email() + " : " + cible.role().label + " -> " + role.label);
    }

    public static void changerActif(String auteur, long id, boolean actif) {
        Utilisateur cible = Database.get().tx(c -> {
            Utilisateur u = UserRepository.verrouiller(c, id);
            if (u == null) throw new BusinessException("Compte introuvable");
            if (!actif) protegerDernierAdmin(c, u);
            UserRepository.majActif(c, id, actif);   // un compte désactivé ne peut plus se connecter, son historique est conservé
            return u;
        });
        Journal.log(auteur, actif ? "COMPTE_REACTIVE" : "COMPTE_DESACTIVE", cible.email());
    }

    public static void anonymiser(String auteur, long id) {
        Utilisateur cible = Database.get().tx(c -> {
            Utilisateur u = UserRepository.verrouiller(c, id);
            if (u == null) throw new BusinessException("Compte introuvable");
            protegerDernierAdmin(c, u);
            UserRepository.anonymiser(c, id);        // l'historique financier est conservé (NF16)
            return u;
        });
        Journal.log(auteur, "COMPTE_ANONYMISE", "compte n° " + cible.id());
    }

    public static List<Utilisateur> utilisateurs(String q, int page, int taille) {
        return Database.get().tx(c -> UserRepository.rechercher(c, q, null, page * taille, taille));
    }

    public static int nombreUtilisateurs(String q) {
        return Database.get().tx(c -> UserRepository.compter(c, q, null));
    }

    public static List<Utilisateur> etudiants(String q, int page, int taille) {
        return Database.get().tx(c -> UserRepository.rechercher(c, q, Role.ETUDIANT, page * taille, taille));
    }

    public static int nombreEtudiants(String q) {
        return Database.get().tx(c -> UserRepository.compter(c, q, Role.ETUDIANT));
    }

    public static Utilisateur parId(long id) {
        return Database.get().tx(c -> UserRepository.parId(c, id));
    }

    /** NF14 : liste des comptes dont le solde diffère du total de leurs opérations (doit être vide). */
    public static List<TransactionRepository.Ecart> verifierSoldes() {
        return Database.get().tx(TransactionRepository::ecartsDeSolde);
    }
}
