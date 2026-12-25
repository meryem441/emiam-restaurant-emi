package ma.emi.emiam.view;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.controller.Ctx;
import ma.emi.emiam.model.LigneHistorique;
import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.service.MenuService;
import ma.emi.emiam.service.Params;
import ma.emi.emiam.service.PaiementSimule;
import ma.emi.emiam.service.ReservationService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

import static ma.emi.emiam.view.Html.esc;

public final class EtudiantView {
    private EtudiantView() {}

    private static String err(String e) { return e == null || e.isEmpty() ? "" : Html.alerte("error", e); }

    public static String jourLong(LocalDate d) {
        String j = d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        return Character.toUpperCase(j.charAt(0)) + j.substring(1) + " " + Fmt.date(d);
    }

    public static String classeStatut(String statut) {
        return switch (statut) {
            case "Réussie", "Confirmée" -> "vert";
            case "En attente" -> "orange";
            case "Échouée" -> "rouge";
            default -> "gris";
        };
    }

    // ---------- solde ----------
    public static String solde(Ctx c, BigDecimal solde, LigneHistorique derniere) {
        StringBuilder sb = new StringBuilder("<p class=\"muted\">Vue d'ensemble</p><h1>Votre solde</h1><div class=\"grille\">");
        if (solde == null) {
            sb.append("<div class=\"card\">").append(Html.alerte("error", "Impossible de lire votre solde. Réessayez plus tard.")).append("</div>");
        } else {
            sb.append("<div class=\"carte-solde\"><div>Carte restaurant</div><div class=\"montant\">").append(Fmt.dh(solde))
              .append("</div><a class=\"btn btn-vert\" href=\"/recharge\">Recharger ma carte</a></div>");
        }
        sb.append("<div class=\"card\"><h2>Dernière opération</h2>");
        if (derniere == null) sb.append("<p class=\"muted\">Aucune opération pour le moment.</p>");
        else sb.append("<p><strong>").append(esc(derniere.description())).append("</strong></p><p class=\"").append(derniere.montant().signum() >= 0 ? "plus" : "moins").append("\">")
              .append(Fmt.signe(derniere.montant())).append("</p><p class=\"muted\">").append(Fmt.dateHeure(derniere.date())).append(" · ").append(esc(derniere.statut())).append("</p>");
        sb.append("<a href=\"/historique\">Voir l'historique</a></div></div>");
        return Layout.page(c, "Votre solde", "solde", sb.toString());
    }

    // ---------- recharge ----------
    public static String recharge(Ctx c, String jeton, String montant, String erreur) {
        StringBuilder sb = new StringBuilder("<p class=\"muted\">Paiement simulé</p><h1>Recharger la carte</h1>").append(err(erreur));
        sb.append("<form method=\"post\" action=\"/recharge\" data-once>").append(Html.csrf(c)).append("<input type=\"hidden\" name=\"jeton\" value=\"").append(esc(jeton)).append("\">");
        sb.append("<div class=\"grille\"><div class=\"card\"><h2>1. Montant</h2><div class=\"montants\">");
        for (int m : new int[]{20, 50, 100, 200}) sb.append("<button type=\"button\" class=\"btn\" data-montant=\"").append(m).append("\">").append(m).append(" DH</button>");
        sb.append("</div>").append(Html.champ("Autre montant (DH)", "montant", "text", montant, "De " + Fmt.montant(Params.dec("recharge_min")) + " à "
            + Fmt.montant(Params.dec("recharge_max")) + " DH · limite de solde : " + Fmt.montant(Params.dec("solde_max")) + " DH", "inputmode=\"decimal\" required"));
        sb.append("</div><div class=\"card\"><h2>2. Carte de test</h2>").append(Html.alerte("info", "Paiement simulé, aucune vraie carte n'est utilisée."))
          .append(Html.champ("Numéro de carte de test", "numero", "text", "4242 4242 4242 4242", null, "inputmode=\"numeric\" autocomplete=\"off\" required"))
          .append("<div class=\"ligne2\">").append(Html.champ("Expiration (MM/AA)", "expiration", "text", "12/30", null, "autocomplete=\"off\" required"))
          .append(Html.champ("Code de test", "cvc", "text", "123", null, "autocomplete=\"off\" required")).append("</div></div></div>");
        sb.append("<div class=\"card\"><div class=\"actions\"><div>À payer : <strong id=\"total\" class=\"chiffre\">").append(esc(montant.isEmpty() ? "0" : montant)).append(" DH</strong></div>")
          .append("<button type=\"submit\" class=\"btn btn-vert\" data-occupe=\"Paiement en cours...\">Payer</button></div></div></form>");
        sb.append("<div class=\"card\"><h2>Cartes de test (démonstration)</h2><div class=\"tablewrap\"><table><tr><th>Numéro</th><th>Résultat</th></tr>")
          .append("<tr><td>4242 4242 4242 4242</td><td>").append(Html.badge("vert", "Réussie")).append(" paiement accepté, solde augmenté</td></tr>")
          .append("<tr><td>4000 0000 0000 0002</td><td>").append(Html.badge("rouge", "Échouée")).append(" carte refusée, solde inchangé</td></tr>")
          .append("<tr><td>4000 0000 0000 0341</td><td>").append(Html.badge("gris", "Annulée")).append(" paiement abandonné, solde inchangé</td></tr>")
          .append("<tr><td>4000 0000 0000 0259</td><td>").append(Html.badge("orange", "En attente")).append(" non finalisé : passe à « échouée » après ")
          .append(Params.integer("expiration_recharge_minutes")).append(" minutes</td></tr></table></div></div>");
        return Layout.page(c, "Recharger la carte", "recharge", sb.toString());
    }

    // ---------- historique ----------
    public static String historique(Ctx c, List<LigneHistorique> lignes, String type, String periode, String du, String au) {
        StringBuilder sb = new StringBuilder("<p class=\"muted\">Lecture seule</p><h1>Historique</h1><div class=\"card\"><form method=\"get\" action=\"/historique\"><div class=\"grille-3\">");
        sb.append("<div class=\"field\"><label for=\"type\">Type</label><select id=\"type\" name=\"type\">").append(Html.option("", "Tous", type))
          .append(Html.option("RECHARGE", "Recharge", type)).append(Html.option("REPAS", "Repas réservé", type))
          .append(Html.option("REMBOURSEMENT", "Remboursement", type)).append(Html.option("AJUSTEMENT", "Ajustement", type)).append("</select></div>");
        sb.append("<div class=\"field\"><label for=\"periode\">Période</label><select id=\"periode\" name=\"periode\">").append(Html.option("", "Toutes", periode))
          .append(Html.option("7", "7 derniers jours", periode)).append(Html.option("30", "30 derniers jours", periode)).append(Html.option("mois", "Mois en cours", periode)).append("</select></div>");
        sb.append("<div class=\"ligne2\">").append(Html.champ("Du", "du", "date", du, null, "")).append(Html.champ("Au", "au", "date", au, null, "")).append("</div></div>")
          .append("<button class=\"btn btn-primary btn-sm\">Filtrer</button> <a class=\"btn btn-light btn-sm\" href=\"/historique\">Réinitialiser</a></form></div>");
        sb.append("<p class=\"muted\">").append(lignes.size()).append(" opération(s) trouvée(s)</p>");
        if (lignes.isEmpty()) sb.append(Html.alerte("info", "Aucune opération pour ces critères."));
        else {
            sb.append("<div class=\"tablewrap\"><table><tr><th>Date et heure</th><th>Type</th><th>Description</th><th class=\"num\">Montant</th><th class=\"num\">Solde après</th><th>Statut</th></tr>");
            for (LigneHistorique l : lignes) {
                sb.append("<tr><td>").append(Fmt.dateHeure(l.date())).append("</td><td>").append(esc(l.type())).append("</td><td>").append(esc(l.description()));
                if (l.rechargeRecuId() != null) sb.append("<br><a href=\"/recu?id=").append(l.rechargeRecuId()).append("\">Reçu (PDF)</a>");
                sb.append("</td><td class=\"num ").append(l.montant().signum() >= 0 ? "plus" : "moins").append("\">").append(Fmt.signe(l.montant())).append("</td><td class=\"num\">")
                  .append(l.soldeApres() == null ? "—" : Fmt.dh(l.soldeApres())).append("</td><td>").append(Html.badge(classeStatut(l.statut()), l.statut())).append("</td></tr>");
            }
            sb.append("</table></div>");
        }
        return Layout.page(c, "Historique", "historique", sb.toString());
    }

    // ---------- menus ----------
    public static String menus(Ctx c, LocalDate jour, List<MenuService.VueService> services) {
        LocalDate premier = Maroc.today(), dernier = MenuService.dernierJourAffiche();
        StringBuilder sb = new StringBuilder("<h1>Menus</h1><div class=\"nav-jours\">");
        sb.append(jour.isAfter(premier) ? "<a class=\"btn btn-light btn-sm\" href=\"/menus?date=" + jour.minusDays(1) + "\">← Précédent</a>" : "<span class=\"btn btn-light btn-sm off\">← Précédent</span>");
        sb.append("<strong>").append(jourLong(jour)).append("</strong>");
        sb.append(jour.isBefore(dernier) ? "<a class=\"btn btn-light btn-sm\" href=\"/menus?date=" + jour.plusDays(1) + "\">Suivant →</a>" : "<span class=\"btn btn-light btn-sm off\">Suivant →</span>").append("</div>");
        for (MenuService.VueService v : services) {
            sb.append("<div class=\"card service\"><h3>").append(esc(v.service().label)).append("</h3>");
            Menu m = v.menu();
            if (m == null) { sb.append("<p class=\"muted\">Aucun menu publié pour ce service.</p></div>"); continue; }
            sb.append("<p>").append(esc(m.description())).append("</p><p><span class=\"prix\">").append(Fmt.dh(m.prix())).append("</span> · ")
              .append(m.restantes()).append(" place(s) restante(s) · début à ").append(m.heureDebut()).append(" ");
            sb.append(switch (v.etat()) {
                case "DISPONIBLE" -> Html.badge("vert", "Disponible");
                case "COMPLET" -> Html.badge("rouge", "Complet");
                case "FERME" -> Html.badge("gris", "Fermé");
                default -> Html.badge("bleu", "Déjà réservé");
            }).append("</p>");
            if (v.etat().equals("DISPONIBLE")) sb.append("<a class=\"btn btn-primary\" href=\"/reserver?menu=").append(m.id()).append("\">Réserver</a>");
            else if (v.etat().equals("FERME")) sb.append("<small>Réservation fermée depuis le ").append(Fmt.dateHeure(MenuService.limiteReservation(m))).append("</small>");
            sb.append("</div>");
        }
        return Layout.page(c, "Menus", "menus", sb.toString());
    }

    public static String recap(Ctx c, ReservationService.Recap r, String erreur) {
        Menu m = r.menu();
        StringBuilder sb = new StringBuilder("<h1>Récapitulatif de la réservation</h1>").append(err(erreur)).append("<div class=\"card service\"><h3>").append(esc(m.service().label))
            .append(" · ").append(jourLong(m.date())).append("</h3><p>").append(esc(m.description())).append("</p>")
            .append("<p>Prix : <strong>").append(Fmt.dh(m.prix())).append("</strong><br>Solde actuel : ").append(Fmt.dh(r.solde())).append("<br>Solde après réservation : ")
            .append(r.manque().signum() > 0 ? "insuffisant" : Fmt.dh(r.soldeApres())).append("</p>");
        if (r.manque().signum() > 0) {
            sb.append(Html.alerte("error", "Il vous manque " + Fmt.dh(r.manque()))).append("<a class=\"btn btn-vert\" href=\"/recharge\">Recharger mon solde</a> ");
        } else {
            sb.append("<form method=\"post\" action=\"/reserver\" data-once>").append(Html.csrf(c)).append("<input type=\"hidden\" name=\"menu\" value=\"").append(m.id())
              .append("\"><button class=\"btn btn-vert\" data-occupe=\"Réservation en cours...\">Confirmer la réservation</button></form> ");
        }
        sb.append("<a class=\"btn btn-light\" href=\"/menus?date=").append(m.date()).append("\">Retour aux menus</a></div>");
        return Layout.page(c, "Réservation", "menus", sb.toString());
    }

    // ---------- réservations ----------
    private static void tableau(StringBuilder sb, Ctx c, List<ResaLigne> l, java.time.LocalDateTime now) {
        if (l.isEmpty()) { sb.append("<p class=\"muted\">Aucune réservation.</p>"); return; }
        sb.append("<div class=\"tablewrap\"><table><tr><th>Numéro</th><th>Date</th><th>Service</th><th class=\"num\">Prix payé</th><th>Statut</th><th></th></tr>");
        for (ResaLigne r : l) {
            sb.append("<tr><td>").append(r.numero()).append("</td><td>").append(Fmt.date(r.date())).append("</td><td>").append(esc(r.service().label)).append("</td><td class=\"num\">")
              .append(Fmt.dh(r.prix())).append("</td><td>").append(Html.badge(r.confirmee() ? "vert" : "gris", r.confirmee() ? "Confirmée" : "Annulée")).append("</td><td>");
            if (r.confirmee() && r.entreeValidee()) {
                sb.append(Html.badge("vert", "Entrée validée à " + r.entreeLe().toLocalTime()));
            } else if (r.confirmee()) {
                if (!r.date().isBefore(now.toLocalDate())) sb.append("<a class=\"btn btn-vert btn-sm\" href=\"/qr?id=").append(r.id()).append("\">Mon QR code</a> ");
                if (r.debut().isBefore(now)) { /* service commencé : plus d'annulation */ }
                else if (ReservationService.annulable(r, now)) sb.append("<a class=\"btn btn-light btn-sm\" href=\"/annuler?id=").append(r.id()).append("\">Annuler</a>");
                else sb.append("<span class=\"btn btn-light btn-sm off\">Annuler</span><br><small>Délai dépassé (limite : ").append(Fmt.dateHeure(MenuService.limiteAnnulation(r))).append(")</small>");
            }
            sb.append("</td></tr>");
        }
        sb.append("</table></div>");
    }

    public static String reservations(Ctx c, List<ResaLigne> toutes) {
        var now = Maroc.now();
        StringBuilder sb = new StringBuilder("<h1>Mes réservations</h1><h2>À venir</h2>");
        tableau(sb, c, toutes.stream().filter(r -> !r.debut().isBefore(now)).toList(), now);
        sb.append("<h2>Passées</h2>");
        tableau(sb, c, toutes.stream().filter(r -> r.debut().isBefore(now)).toList(), now);
        return Layout.page(c, "Mes réservations", "reservations", sb.toString());
    }

    public static String qr(Ctx c, ResaLigne r) {
        String corps = "<h1>Mon QR code d'entrée</h1><div class=\"card centre\">";
        if (r.entreeValidee()) corps += Html.alerte("success", "Entrée déjà validée le " + Fmt.dateHeure(r.entreeLe()) + ".");
        else corps += "<img class=\"qr\" src=\"/qr.svg?id=" + r.id() + "\" alt=\"QR code de la réservation " + r.numero() + "\">";
        return Layout.page(c, "Mon QR code", "reservations", corps + "<p><strong>" + r.numero() + "</strong><br>" + esc(r.service().label) + " · " + jourLong(r.date()) + " · début " + r.heure() + "</p>"
            + "<p class=\"muted\">Présentez ce QR code au personnel du restaurant à l'entrée. Il n'est valable que le jour du service et ne peut servir qu'une seule fois.</p>"
            + "<p><small>Code de secours : <code>" + esc(r.codeQr()) + "</code></small></p><a class=\"btn btn-light\" href=\"/reservations\">Retour à mes réservations</a></div>");
    }

    public static String confirmerAnnulation(Ctx c, ResaLigne r) {
        return Layout.page(c, "Annuler", "reservations", "<h1>Annuler la réservation ?</h1><div class=\"card\"><p><strong>" + r.numero() + "</strong> · " + esc(r.service().label) + " du "
            + Fmt.date(r.date()) + "</p><p>Le prix payé (<strong>" + Fmt.dh(r.prix()) + "</strong>) vous sera remboursé en totalité et la place sera libérée. Cette action est définitive : une réservation annulée ne peut pas être réactivée.</p>"
            + "<form method=\"post\" action=\"/annuler\" class=\"actions\" data-once>" + Html.csrf(c) + "<input type=\"hidden\" name=\"id\" value=\"" + r.id()
            + "\"><button class=\"btn btn-danger\" data-occupe=\"Annulation...\">Oui, annuler et me rembourser</button> <a class=\"btn btn-light\" href=\"/reservations\">Non, garder</a></form></div>");
    }
}
