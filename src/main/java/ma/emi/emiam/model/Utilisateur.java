package ma.emi.emiam.model;

import java.math.BigDecimal;

public record Utilisateur(long id, String nom, String prenom, String email, String identifiant, Role role,
                          BigDecimal solde, boolean actif, boolean confirme, boolean alertesEmail,
                          boolean alerteEnvoyee) {
    public String nomComplet() { return prenom + " " + nom; }
}
