package ma.emi.emiam.service;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.ReservationRepository;

import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Contrôle à l'entrée du restaurant : le personnel scanne le QR de l'étudiant, l'entrée est validée une seule fois. */
public final class ControleService {
    private ControleService() {}

    public enum Etat { VALIDE, DEJA_UTILISE, ANNULEE, AUTRE_JOUR, TROP_TOT, TROP_TARD, INCONNU }

    public record Resultat(Etat etat, ResaLigne reservation, String message) {
        public boolean ok() { return etat == Etat.VALIDE; }
    }

    private static final Pattern CODE = Pattern.compile("([0-9a-f]{32})");

    /** Accepte l'adresse complète lue dans le QR ou le code seul (saisi à la main ou envoyé par une douchette). */
    public static String extraireCode(String saisie) {
        if (saisie == null) return null;
        Matcher m = CODE.matcher(saisie.trim().toLowerCase());
        String dernier = null;
        while (m.find()) dernier = m.group(1);
        return dernier;
    }

    private static Resultat evaluer(ResaLigne r, LocalDateTime now) {
        if (r == null) return new Resultat(Etat.INCONNU, null, "QR code inconnu : cette réservation n'existe pas.");
        if (!r.confirmee()) return new Resultat(Etat.ANNULEE, r, "Réservation annulée : entrée refusée.");
        if (r.entreeValidee()) return new Resultat(Etat.DEJA_UTILISE, r, "Déjà utilisé : entrée validée le " + Fmt.dateHeure(r.entreeLe()) + ".");
        if (!r.date().equals(now.toLocalDate()))
            return new Resultat(Etat.AUTRE_JOUR, r, "Cette réservation est pour le " + Fmt.date(r.date()) + " (" + r.service().label + "), pas pour aujourd'hui.");
        LocalDateTime ouverture = r.debut().minusMinutes(Params.integer("controle_avant_min")), fermeture = r.debut().plusMinutes(Params.integer("controle_apres_min"));
        if (now.isBefore(ouverture)) return new Resultat(Etat.TROP_TOT, r, "Trop tôt : le contrôle de ce service ouvre à " + ouverture.toLocalTime() + ".");
        if (now.isAfter(fermeture)) return new Resultat(Etat.TROP_TARD, r, "Trop tard : le contrôle de ce service a fermé à " + fermeture.toLocalTime() + ".");
        return new Resultat(Etat.VALIDE, r, "Réservation valide : vous pouvez valider l'entrée.");
    }

    /** Vérifie sans rien modifier (affichage avant validation). */
    public static Resultat verifier(String saisie) {
        String code = extraireCode(saisie);
        if (code == null) return new Resultat(Etat.INCONNU, null, "Code illisible : scannez le QR ou saisissez le code de 32 caractères.");
        return Database.get().tx(c -> evaluer(ReservationRepository.parCode(c, code), Maroc.now()));
    }

    /** Valide l'entrée : une seule fois, même si deux contrôleurs scannent en même temps. */
    public static Resultat validerEntree(Utilisateur controleur, String saisie) {
        String code = extraireCode(saisie);
        if (code == null) return new Resultat(Etat.INCONNU, null, "Code illisible : scannez le QR ou saisissez le code de 32 caractères.");
        Resultat res = Database.get().tx(c -> {
            ReservationRepository.verrouillerParCode(c, code);
            LocalDateTime now = Maroc.now();
            ResaLigne r = ReservationRepository.parCode(c, code);
            Resultat avant = evaluer(r, now);
            if (!avant.ok()) return avant;
            if (ReservationRepository.marquerEntree(c, r.id(), now, controleur.nomComplet()) != 1) return evaluer(ReservationRepository.parCode(c, code), now);
            return new Resultat(Etat.VALIDE, ReservationRepository.parCode(c, code), "Entrée validée à " + now.toLocalTime() + ".");
        });
        if (res.ok()) Journal.log(controleur.nomComplet(), "ENTREE_VALIDEE", res.reservation().numero() + " " + res.reservation().identifiant());
        else Journal.log(controleur.nomComplet(), "ENTREE_REFUSEE", res.etat() + (res.reservation() == null ? "" : " " + res.reservation().numero()));
        return res;
    }
}
