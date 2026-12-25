package ma.emi.emiam.model;

public enum StatutRecharge {
    EN_ATTENTE("En attente"), REUSSIE("Réussie"), ECHOUEE("Échouée"), ANNULEE("Annulée");
    public final String label;
    StatutRecharge(String label) { this.label = label; }
}
