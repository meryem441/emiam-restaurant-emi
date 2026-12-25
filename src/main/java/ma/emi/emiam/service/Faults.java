package ma.emi.emiam.service;

/** Pannes simulées, utilisées uniquement par les tests automatiques (NF13 : aucune opération partielle). */
public final class Faults {
    private Faults() {}
    public static volatile boolean panneApresDebit = false;
    public static volatile boolean panneApresCredit = false;
    public static volatile boolean panneApresRemboursement = false;

    static void point(boolean actif, String nom) {
        if (actif) throw new IllegalStateException("Panne simulée : " + nom);
    }
}
