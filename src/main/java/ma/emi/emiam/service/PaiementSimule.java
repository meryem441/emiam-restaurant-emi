package ma.emi.emiam.service;

/**
 * Module de paiement SIMULÉ, séparé du reste (cahier des charges, étape 5) : aucun contact avec une banque,
 * aucun numéro de carte n'est conservé. Une vraie version pourra le remplacer sans changer les règles métier.
 */
public final class PaiementSimule {
    private PaiementSimule() {}

    public enum Issue { ACCEPTE, REFUSE, ABANDON, EN_ATTENTE }

    public record Reponse(Issue issue, String message) {}

    public static final String CARTE_ACCEPTEE = "4242424242424242";
    public static final String CARTE_REFUSEE = "4000000000000002";
    public static final String CARTE_ABANDON = "4000000000000341";
    public static final String CARTE_EN_ATTENTE = "4000000000000259";

    public static Reponse autoriser(String numeroCarte) {
        String n = numeroCarte.replaceAll("\\D", "");
        return switch (n) {
            case CARTE_ACCEPTEE -> new Reponse(Issue.ACCEPTE, "paiement accepté");
            case CARTE_REFUSEE -> new Reponse(Issue.REFUSE, "carte refusée");
            case CARTE_ABANDON -> new Reponse(Issue.ABANDON, "paiement abandonné");
            case CARTE_EN_ATTENTE -> new Reponse(Issue.EN_ATTENTE, "paiement non finalisé");
            default -> new Reponse(Issue.REFUSE, "carte inconnue : utilisez une carte de test");
        };
    }
}
