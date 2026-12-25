package ma.emi.emiam.model;

public enum Role {
    ETUDIANT("Étudiant"), REGISSEUR("Régisseur"), ADMINISTRATEUR("Administrateur");
    public final String label;
    Role(String label) { this.label = label; }
}
