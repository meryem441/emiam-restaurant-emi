package ma.emi.emiam.service;

import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.UserRepository;

/** F21 : l'utilisateur modifie son nom, son prénom, son mot de passe (en donnant l'ancien) et ses alertes ; l'email et l'identifiant restent fixes. */
public final class ProfileService {
    private ProfileService() {}

    public static void modifier(long userId, String nom, String prenom, boolean alertes, String ancienMdp, String nouveauMdp) {
        if (nom == null || nom.isBlank() || prenom == null || prenom.isBlank()) throw new BusinessException("Le nom et le prénom sont obligatoires");
        if (nom.trim().length() > 100 || prenom.trim().length() > 100) throw new BusinessException("Le nom ou le prénom est trop long");
        boolean changerMdp = nouveauMdp != null && !nouveauMdp.isEmpty();
        PasswordHasher.Hache h = null;
        if (changerMdp) {
            UserRepository.Creds cr = Database.get().tx(c -> UserRepository.credsParId(c, userId));
            if (ancienMdp == null || !PasswordHasher.verifier(ancienMdp, cr.hash(), cr.sel())) throw new BusinessException("L'ancien mot de passe est incorrect");
            if (!AuthService.mdpValide(nouveauMdp)) throw new BusinessException(AuthService.REGLE_MDP);
            h = PasswordHasher.hacher(nouveauMdp);
        }
        final PasswordHasher.Hache hache = h;
        Utilisateur u = Database.get().tx(c -> {
            UserRepository.majProfil(c, userId, nom.trim(), prenom.trim(), alertes);
            if (hache != null) UserRepository.majMotDePasse(c, userId, hache.hash(), hache.sel());
            return UserRepository.parId(c, userId);
        });
        Journal.log(u.nomComplet(), "PROFIL_MODIFIE", changerMdp ? "mot de passe changé" : "informations modifiées");
    }
}
