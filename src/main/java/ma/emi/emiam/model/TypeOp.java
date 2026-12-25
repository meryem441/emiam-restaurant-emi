package ma.emi.emiam.model;

public enum TypeOp {
    RECHARGE("Recharge"), REPAS("Repas réservé"), REMBOURSEMENT("Remboursement"), AJUSTEMENT("Ajustement");
    public final String label;
    TypeOp(String label) { this.label = label; }
}
