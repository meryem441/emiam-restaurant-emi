package ma.emi.emiam.view;

import ma.emi.emiam.controller.Ctx;

/** Petits outils HTML. Tout texte venant d'un utilisateur est échappé à l'affichage (NF11, protection contre l'injection de scripts). */
public final class Html {
    private Html() {}

    public static String esc(Object o) {
        if (o == null) return "";
        String s = o.toString();
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(ch);
            }
        }
        return sb.toString();
    }

    public static String csrf(Ctx c) {
        return "<input type=\"hidden\" name=\"csrf\" value=\"" + esc(c.session.csrf) + "\">";
    }

    public static String champ(String label, String name, String type, String valeur, String aide, String attrs) {
        return "<div class=\"field\"><label for=\"" + name + "\">" + esc(label) + "</label><input id=\"" + name + "\" name=\"" + name + "\" type=\"" + type
            + "\" value=\"" + esc(valeur) + "\" " + (attrs == null ? "" : attrs) + ">" + (aide == null ? "" : "<small>" + esc(aide) + "</small>") + "</div>";
    }

    public static String alerte(String type, String message) {
        return "<div class=\"alert alert-" + type + "\" role=\"" + (type.equals("error") ? "alert" : "status") + "\">" + esc(message) + "</div>";
    }

    public static String option(String valeur, String label, String selectionne) {
        return "<option value=\"" + esc(valeur) + "\"" + (valeur.equals(selectionne) ? " selected" : "") + ">" + esc(label) + "</option>";
    }

    public static String badge(String classe, String texte) { return "<span class=\"badge badge-" + classe + "\">" + esc(texte) + "</span>"; }
}
