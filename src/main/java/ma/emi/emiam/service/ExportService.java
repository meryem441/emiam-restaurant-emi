package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.ReservationRepository;
import ma.emi.emiam.repository.TransactionRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** F31 : export des réservations ou des recharges d'une période en Excel ou PDF ; F22 : reçu PDF d'une recharge. */
public final class ExportService {
    private ExportService() {}

    public record Fichier(String nom, String contentType, byte[] donnees) {}

    private static void verifierPeriode(LocalDate du, LocalDate au) {
        if (du == null || au == null) throw new BusinessException("Choisissez une période (dates de début et de fin)");
        if (au.isBefore(du)) throw new BusinessException("La date de fin doit être après la date de début");
        if (ChronoUnit.DAYS.between(du, au) > 366) throw new BusinessException("La période ne peut pas dépasser un an");
    }

    /** Retourne null si la période ne contient aucune donnée (l'écran affiche « Aucune donnée sur cette période »). */
    public static Fichier reservations(LocalDate du, LocalDate au, String format) {
        verifierPeriode(du, au);
        List<ResaLigne> lignes = Database.get().tx(c -> ReservationRepository.periode(c, du, au));
        if (lignes.isEmpty()) return null;
        List<String> ent = List.of("Date", "Service", "Nom", "Prénom", "Identifiant", "Prix (DH)", "Statut");
        List<List<Object>> xl = new ArrayList<>();
        List<String[]> pdf = new ArrayList<>();
        for (ResaLigne r : lignes) {
            String statut = r.confirmee() ? "Confirmée" : "Annulée";
            xl.add(List.of(Fmt.date(r.date()), r.service().label, r.nom(), r.prenom(), r.identifiant(), r.prix(), statut));
            pdf.add(new String[]{Fmt.date(r.date()), r.service().label, r.nom(), r.prenom(), r.identifiant(), Fmt.montant(r.prix()), statut});
        }
        return fichier("reservations", "Réservations", du, au, format, ent, xl, pdf, new float[]{80, 100, 140, 140, 100, 80, 80});
    }

    public static Fichier recharges(LocalDate du, LocalDate au, String format) {
        verifierPeriode(du, au);
        List<TransactionRepository.RechargeLigne> lignes = Database.get().tx(c ->
            TransactionRepository.rechargesPeriode(c, du.atStartOfDay(), au.plusDays(1).atStartOfDay()));
        if (lignes.isEmpty()) return null;
        List<String> ent = List.of("Date et heure", "Nom", "Prénom", "Identifiant", "Montant (DH)", "Statut");
        List<List<Object>> xl = new ArrayList<>();
        List<String[]> pdf = new ArrayList<>();
        for (var r : lignes) {
            xl.add(List.of(Fmt.dateHeure(r.date()), r.nom(), r.prenom(), r.identifiant(), r.montant(), r.statut()));
            pdf.add(new String[]{Fmt.dateHeure(r.date()), r.nom(), r.prenom(), r.identifiant(), Fmt.montant(r.montant()), r.statut()});
        }
        return fichier("recharges", "Recharges", du, au, format, ent, xl, pdf, new float[]{110, 150, 150, 110, 90, 90});
    }

    private static Fichier fichier(String base, String titre, LocalDate du, LocalDate au, String format, List<String> ent,
                                   List<List<Object>> xl, List<String[]> pdf, float[] largeurs) {
        String nom = base + "_" + du + "_" + au;
        if ("pdf".equals(format)) {
            return new Fichier(nom + ".pdf", "application/pdf", tablePdf(titre + " du " + Fmt.date(du) + " au " + Fmt.date(au), ent, pdf, largeurs));
        }
        return new Fichier(nom + ".xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", XlsxWriter.creer(titre, ent, xl));
    }

    private static byte[] tablePdf(String titre, List<String> ent, List<String[]> lignes, float[] largeurs) {
        PdfWriter pdf = new PdfWriter(842, 595);
        float y = 545;
        pdf.texte(40, y, 15, true, "Emiam - Restaurant EMI : " + titre);
        y -= 16;
        pdf.texte(40, y, 8, false, "Édité le " + Fmt.dateHeure(Maroc.now()) + " - " + lignes.size() + " ligne(s)");
        y -= 22;
        y = entete(pdf, ent, largeurs, y);
        for (String[] l : lignes) {
            if (y < 45) {
                pdf.nouvellePage();
                y = entete(pdf, ent, largeurs, 550);
            }
            float x = 40;
            for (int i = 0; i < l.length; i++) {
                pdf.texte(x, y, 9, false, coupe(l[i], (int) (largeurs[i] / 5)));
                x += largeurs[i];
            }
            y -= 14;
        }
        return pdf.build();
    }

    private static float entete(PdfWriter pdf, List<String> ent, float[] largeurs, float y) {
        float x = 40;
        for (int i = 0; i < ent.size(); i++) {
            pdf.texte(x, y, 9, true, ent.get(i));
            x += largeurs[i];
        }
        pdf.ligne(40, y - 4, 802, y - 4);
        return y - 18;
    }

    private static String coupe(String s, int max) { return s.length() <= max ? s : s.substring(0, Math.max(1, max - 1)) + "."; }

    /** Reçu à numéro unique : date et heure, nom, prénom, montant, solde après. */
    public static byte[] recuPdf(RechargeService.DonneesRecu d) {
        PdfWriter pdf = new PdfWriter(595, 842);
        pdf.texte(60, 770, 22, true, "Emiam");
        pdf.texte(60, 750, 11, false, "Restaurant de l'École Mohammadia d'Ingénieurs");
        pdf.ligne(60, 740, 535, 740);
        pdf.texte(60, 710, 16, true, "Reçu de recharge " + d.recharge().numeroRecu());
        String[][] lignes = {
            {"Date et heure", Fmt.dateHeure(d.operation().dateHeure())},
            {"Nom", d.utilisateur().nom()},
            {"Prénom", d.utilisateur().prenom()},
            {"Identifiant", d.utilisateur().identifiant()},
            {"Montant rechargé", Fmt.dh(d.operation().montant())},
            {"Solde après la recharge", Fmt.dh(d.operation().soldeApres())}
        };
        float y = 670;
        for (String[] l : lignes) {
            pdf.texte(60, y, 12, true, l[0]);
            pdf.texte(260, y, 12, false, l[1]);
            y -= 26;
        }
        pdf.ligne(60, y, 535, y);
        pdf.texte(60, y - 20, 9, false, "Paiement simulé : document de démonstration, sans valeur comptable.");
        return pdf.build();
    }
}
