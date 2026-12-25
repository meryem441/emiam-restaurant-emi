package ma.emi.emiam;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** Formats d'affichage : « 125,50 DH », dates JJ/MM/AAAA. */
public final class Fmt {
    private Fmt() {}

    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static DecimalFormat df(String p) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setDecimalSeparator(',');
        s.setGroupingSeparator('\u00A0');
        return new DecimalFormat(p, s);
    }

    public static String montant(BigDecimal v) { return df("#,##0.00").format(v); }
    public static String dh(BigDecimal v) { return montant(v) + " DH"; }
    public static String signe(BigDecimal v) { return (v.signum() > 0 ? "+" : "") + dh(v); }
    /** 20 -> « 20 », 12.5 -> « 12,5 » (pour les messages sur les limites). */
    public static String nombre(BigDecimal v) { return df("#,##0.##").format(v); }
    public static String date(LocalDate d) { return d.format(DATE); }
    public static String dateHeure(LocalDateTime d) { return d.format(DATE_HEURE); }

    /** Montant saisi : « 50 », « 50,5 », « 50.25 ». Retourne null si ce n'est pas un nombre à 2 décimales au plus. */
    public static BigDecimal parseMontant(String s) {
        if (s == null) return null;
        String t = s.replace("\u00A0", "").replace(" ", "").replace(',', '.');
        if (!t.matches("-?\\d{1,9}(\\.\\d{1,2})?")) return null;
        return new BigDecimal(t).setScale(2);
    }

    /** Date saisie au format ISO (champ date du navigateur) ou JJ/MM/AAAA. */
    public static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        try {
            return t.contains("/") ? LocalDate.parse(t, DATE) : LocalDate.parse(t);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
