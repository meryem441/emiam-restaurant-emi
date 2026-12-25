package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.Sql;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Paramètres modifiables sans toucher au code (cahier des charges, tableau 4.4 et NF19). Stockés dans la table « parametres ». */
public final class Params {
    private Params() {}

    public enum Type { DEC, INT, TEXT, BOOL }

    public record Def(String cle, String label, String defaut, Type type, Role editeur) {}

    public static final List<Def> DEFS = List.of(
        new Def("recharge_min", "Montant minimum d'une recharge (DH)", "20", Type.DEC, Role.REGISSEUR),
        new Def("recharge_max", "Montant maximum d'une recharge (DH)", "500", Type.DEC, Role.REGISSEUR),
        new Def("solde_max", "Solde maximum autorisé (DH)", "1000", Type.DEC, Role.REGISSEUR),
        new Def("delai_reservation_h", "Délai limite de réservation (heures avant le début du service)", "12", Type.INT, Role.REGISSEUR),
        new Def("delai_annulation_h", "Délai limite d'annulation (heures avant le début du service)", "12", Type.INT, Role.REGISSEUR),
        new Def("seuil_alerte", "Seuil d'alerte de solde faible (DH)", "30", Type.DEC, Role.REGISSEUR),
        new Def("jours_menus", "Nombre de jours de menus affichés", "7", Type.INT, Role.REGISSEUR),
        new Def("controle_avant_min", "Contrôle QR : ouverture avant le début du service (minutes)", "60", Type.INT, Role.REGISSEUR),
        new Def("controle_apres_min", "Contrôle QR : fermeture après le début du service (minutes)", "180", Type.INT, Role.REGISSEUR),
        new Def("echecs_blocage", "Échecs de connexion avant blocage", "5", Type.INT, Role.ADMINISTRATEUR),
        new Def("blocage_minutes", "Durée du blocage après échecs (minutes)", "15", Type.INT, Role.ADMINISTRATEUR),
        new Def("inactivite_minutes", "Inactivité avant déconnexion automatique (minutes)", "30", Type.INT, Role.ADMINISTRATEUR),
        new Def("validite_reset_minutes", "Validité du lien de réinitialisation (minutes)", "60", Type.INT, Role.ADMINISTRATEUR),
        new Def("expiration_recharge_minutes", "Durée avant expiration d'une recharge en attente (minutes)", "30", Type.INT, Role.ADMINISTRATEUR),
        new Def("domaine_email", "Domaine des emails de l'école (vide = tout domaine accepté)", "emi.ac.ma", Type.TEXT, Role.ADMINISTRATEUR),
        new Def("confirmation_email", "Exiger la confirmation de l'email à l'inscription (true/false)", "true", Type.BOOL, Role.ADMINISTRATEUR),
        new Def("email_panne_simulee", "Simuler une panne d'envoi d'email pour les tests (true/false)", "false", Type.BOOL, Role.ADMINISTRATEUR)
    );

    private static final Map<String, String> cache = new ConcurrentHashMap<>();

    /** Crée les valeurs par défaut manquantes puis charge tous les paramètres en mémoire. */
    public static void charger(Database db) {
        db.tx(c -> {
            for (Def d : DEFS) {
                if (Sql.one(c, "SELECT cle FROM parametres WHERE cle = ?", r -> r.getString(1), d.cle()) == null)
                    Sql.exec(c, "INSERT INTO parametres (cle, valeur) VALUES (?,?)", d.cle(), d.defaut());
            }
            cache.clear();
            for (String[] kv : Sql.list(c, "SELECT cle, valeur FROM parametres", r -> new String[]{r.getString(1), r.getString(2)}))
                cache.put(kv[0], kv[1]);
            return null;
        });
    }

    public static String str(String cle) {
        String v = cache.get(cle);
        if (v != null) return v;
        for (Def d : DEFS) if (d.cle().equals(cle)) return d.defaut();
        throw new IllegalArgumentException("Paramètre inconnu : " + cle);
    }

    public static BigDecimal dec(String cle) { return new BigDecimal(str(cle)); }
    public static int integer(String cle) { return Integer.parseInt(str(cle)); }
    public static boolean bool(String cle) { return Boolean.parseBoolean(str(cle)); }

    public static Def def(String cle) {
        return DEFS.stream().filter(d -> d.cle().equals(cle)).findFirst().orElseThrow();
    }

    /** Valide puis enregistre une nouvelle valeur. Retourne la valeur normalisée. */
    public static void modifier(String cle, String saisie, String auteur) {
        Def d = def(cle);
        String v = saisie == null ? "" : saisie.trim();
        switch (d.type()) {
            case DEC -> {
                BigDecimal b = Fmt.parseMontant(v);
                if (b == null || b.signum() < 0) throw new BusinessException("« " + d.label() + " » : saisissez un nombre positif (2 décimales au plus)");
                if (b.signum() == 0 && !cle.equals("seuil_alerte")) throw new BusinessException("« " + d.label() + " » doit être supérieur à 0");
                v = b.stripTrailingZeros().toPlainString();
            }
            case INT -> {
                try {
                    int n = Integer.parseInt(v);
                    boolean zeroOk = cle.startsWith("delai_");
                    if (n < (zeroOk ? 0 : 1)) throw new NumberFormatException();
                    v = String.valueOf(n);
                } catch (NumberFormatException e) {
                    throw new BusinessException("« " + d.label() + " » : saisissez un entier valide");
                }
            }
            case BOOL -> {
                if (!v.equals("true") && !v.equals("false")) throw new BusinessException("« " + d.label() + " » : saisissez true ou false");
            }
            case TEXT -> v = v.toLowerCase();
        }
        // cohérence entre les limites
        BigDecimal min = cle.equals("recharge_min") ? new BigDecimal(v) : dec("recharge_min");
        BigDecimal max = cle.equals("recharge_max") ? new BigDecimal(v) : dec("recharge_max");
        BigDecimal soldeMax = cle.equals("solde_max") ? new BigDecimal(v) : dec("solde_max");
        if (cle.startsWith("recharge_") || cle.equals("solde_max")) {
            if (min.compareTo(max) > 0) throw new BusinessException("Le montant minimum ne peut pas dépasser le montant maximum");
            if (max.compareTo(soldeMax) > 0) throw new BusinessException("Le montant maximum d'une recharge ne peut pas dépasser le solde maximum");
        }
        final String valeur = v;
        Database.get().tx(c -> {
            Sql.exec(c, "UPDATE parametres SET valeur = ? WHERE cle = ?", valeur, cle);
            return null;
        });
        cache.put(cle, valeur);
        Journal.log(auteur, "PARAMETRE_MODIFIE", cle + " = " + valeur);
    }
}
