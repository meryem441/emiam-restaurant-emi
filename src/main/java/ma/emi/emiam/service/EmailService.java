package ma.emi.emiam.service;

import ma.emi.emiam.Config;
import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MiscRepository;

import java.math.BigDecimal;

/**
 * Envoi d'emails. Mode « capture » (cahier des charges, étape 5) : les emails ne partent pas vers de vrais étudiants,
 * ils sont enregistrés et consultables sur la page /dev/emails. Un échec d'envoi n'annule jamais l'opération (F23).
 */
public final class EmailService {
    private EmailService() {}

    public static String baseUrl() { return Config.get("app.base_url", "http://localhost:" + Config.get("http.port", "8080")); }

    /** Meilleur effort : ne lève jamais d'exception, écrit l'échec dans le journal. */
    public static void envoyer(String destinataire, String sujet, String corps) {
        try {
            if (Params.bool("email_panne_simulee")) throw new IllegalStateException("serveur SMTP indisponible (panne simulée)");
            Database.get().tx(c -> {
                MiscRepository.mail(c, Maroc.now(), destinataire, sujet, corps);
                return null;
            });
        } catch (RuntimeException e) {
            Journal.log("système", "EMAIL_ECHEC", destinataire + " — " + sujet + " — " + e.getMessage());
        }
    }

    public static void confirmationCompte(Utilisateur u, String jeton) {
        envoyer(u.email(), "Emiam — Confirmez votre adresse email",
            "Bonjour " + u.prenom() + ",\n\nMerci de vous être inscrit(e) sur Emiam. Pour activer votre compte, ouvrez ce lien :\n"
                + baseUrl() + "/confirmer?token=" + jeton + "\n\nSi vous n'êtes pas à l'origine de cette inscription, ignorez ce message.\n\nRestaurant de l'EMI");
    }

    public static void reinitialisation(Utilisateur u, String jeton) {
        envoyer(u.email(), "Emiam — Réinitialisation de votre mot de passe",
            "Bonjour " + u.prenom() + ",\n\nPour choisir un nouveau mot de passe, ouvrez ce lien (valable " + Params.integer("validite_reset_minutes")
                + " minutes, utilisable une seule fois) :\n" + baseUrl() + "/reinitialiser?token=" + jeton
                + "\n\nSi vous n'avez rien demandé, ignorez ce message.\n\nRestaurant de l'EMI");
    }

    /** F23 : numéro, date, service, prix, type d'opération et nouveau solde. */
    public static void operationReservation(Utilisateur u, ResaLigne r, String typeOperation, BigDecimal nouveauSolde) {
        envoyer(u.email(), "Emiam — " + typeOperation + " " + r.numero(),
            "Bonjour " + u.prenom() + ",\n\nType d'opération : " + typeOperation + "\nNuméro de réservation : " + r.numero()
                + "\nDate : " + Fmt.date(r.date()) + "\nService : " + r.service().label + " (début " + r.heure() + ")\nPrix : " + Fmt.dh(r.prix())
                + "\nNouveau solde : " + Fmt.dh(nouveauSolde)
                + (typeOperation.equals("Réservation") ? "\n\nVotre QR code d'entrée est disponible dans « Mes réservations » : " + baseUrl() + "/reservations" : "") + "\n\nRestaurant de l'EMI");
    }

    /** F30 : alerte de solde faible (désactivable dans le profil). */
    public static void alerteSoldeBas(Utilisateur u, BigDecimal solde) {
        if (!u.alertesEmail()) return;
        envoyer(u.email(), "Emiam — Votre solde est faible",
            "Bonjour " + u.prenom() + ",\n\nVotre solde est de " + Fmt.dh(solde) + ", sous le seuil d'alerte de " + Fmt.dh(Params.dec("seuil_alerte"))
                + ". Pensez à recharger votre carte : " + baseUrl() + "/recharge\n\nVous pouvez désactiver cette alerte dans votre profil.\n\nRestaurant de l'EMI");
    }
}
