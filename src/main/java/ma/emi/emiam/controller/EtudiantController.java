package ma.emi.emiam.controller;

import ma.emi.emiam.Fmt;
import ma.emi.emiam.Maroc;
import ma.emi.emiam.model.LigneHistorique;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.service.BalanceService;
import ma.emi.emiam.service.BusinessException;
import ma.emi.emiam.service.CancellationService;
import ma.emi.emiam.service.ExportService;
import ma.emi.emiam.service.MenuService;
import ma.emi.emiam.service.PasswordHasher;
import ma.emi.emiam.service.RechargeService;
import ma.emi.emiam.service.ReservationService;
import ma.emi.emiam.service.SoldeInsuffisantException;
import ma.emi.emiam.view.EtudiantView;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static ma.emi.emiam.controller.Router.Acces.ETUDIANT;

/** Écrans de l'étudiant : solde, recharge, historique, menus, réservations. */
public final class EtudiantController {
    private EtudiantController() {}

    private static String nouveauJeton(Ctx c) {
        String j = PasswordHasher.jetonAleatoire().substring(0, 32);
        c.session.jetons.add(j);
        return j;
    }

    /** Une réservation CONFIRMÉE de l'étudiant connecté (sinon accès refusé : un étudiant ne voit que ses propres QR codes, C4). */
    private static ResaLigne maReservation(Ctx c) {
        ResaLigne res = ReservationService.mesReservations(c.user.id()).stream().filter(x -> x.id() == c.qLong("id", -1)).findFirst().orElse(null);
        if (res == null) throw new ma.emi.emiam.service.AccesRefuseException();
        if (!res.confirmee()) throw new BusinessException("Cette réservation est annulée : il n'y a plus de QR code.");
        return res;
    }

    public static void register(Router r) {
        r.get("/solde", ETUDIANT, c -> {
            RechargeService.expirerRechargesEnAttente();
            BigDecimal solde = null;
            try { solde = BalanceService.solde(c.user.id()); } catch (RuntimeException e) { /* l'écran affiche une erreur, jamais 0,00 DH */ }
            List<LigneHistorique> h = BalanceService.historique(c.user.id(), null, null, null);
            c.html(200, EtudiantView.solde(c, solde, h.isEmpty() ? null : h.get(0)));
        });

        r.get("/recharge", ETUDIANT, c -> c.html(200, EtudiantView.recharge(c, nouveauJeton(c), "50", null)));
        r.post("/recharge", ETUDIANT, c -> {
            String jeton = c.f("jeton");
            if (!c.session.jetons.remove(jeton)) {    // double clic ou formulaire rejoué : un seul crédit
                c.flash("warn", "Cette demande de recharge a déjà été traitée. Vérifiez votre historique.");
                c.redirect("/historique");
                return;
            }
            try {
                RechargeService.Resultat res = RechargeService.recharger(c.user.id(), c.f("montant"), c.f("numero"), c.f("expiration"), c.f("cvc"), jeton);
                switch (res.statut()) {
                    case REUSSIE -> { c.flash("success", res.message()); c.redirect("/solde"); }
                    case EN_ATTENTE -> { c.flash("warn", res.message()); c.redirect("/historique"); }
                    default -> { c.flash("error", res.message()); c.redirect("/recharge"); }
                }
            } catch (BusinessException e) {
                c.html(200, EtudiantView.recharge(c, nouveauJeton(c), c.f("montant"), e.getMessage()));
            }
        });

        r.get("/historique", ETUDIANT, c -> {
            LocalDate du = Fmt.parseDate(c.q("du")), au = Fmt.parseDate(c.q("au"));
            String periode = c.q("periode");
            LocalDate today = Maroc.today();
            if (du == null && au == null) {
                switch (periode) {
                    case "7" -> du = today.minusDays(7);
                    case "30" -> du = today.minusDays(30);
                    case "mois" -> du = today.withDayOfMonth(1);
                    default -> { }
                }
            }
            List<LigneHistorique> l = BalanceService.historique(c.user.id(), c.q("type"), du, au);
            c.html(200, EtudiantView.historique(c, l, c.q("type"), periode, c.q("du"), c.q("au")));
        });

        r.get("/recu", ETUDIANT, c -> {
            var d = RechargeService.recu(c.user.id(), c.qLong("id", -1));
            c.fichier("application/pdf", d.recharge().numeroRecu() + ".pdf", ExportService.recuPdf(d));
        });

        r.get("/menus", ETUDIANT, c -> {
            LocalDate jour = Fmt.parseDate(c.q("date"));
            LocalDate premier = Maroc.today(), dernier = MenuService.dernierJourAffiche();
            if (jour == null || jour.isBefore(premier)) jour = premier;
            if (jour.isAfter(dernier)) jour = dernier;
            c.html(200, EtudiantView.menus(c, jour, MenuService.menusDuJour(c.user.id(), jour)));
        });

        r.get("/reserver", ETUDIANT, c -> {
            try {
                c.html(200, EtudiantView.recap(c, ReservationService.recapitulatif(c.user.id(), c.qLong("menu", -1)), null));
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
                c.redirect("/menus");
            }
        });
        r.post("/reserver", ETUDIANT, c -> {
            long menu = c.fLong("menu", -1);
            try {
                ReservationService.Confirmation cf = ReservationService.reserver(c.user.id(), menu);
                c.flash("success", "Réservation " + cf.reservation().numero() + " confirmée. Nouveau solde : " + Fmt.dh(cf.nouveauSolde()));
                c.redirect("/reservations");
            } catch (SoldeInsuffisantException e) {
                var rec = ReservationService.recapitulatif(c.user.id(), menu);    // montre « Il vous manque X DH » et le bouton Recharger
                c.html(200, EtudiantView.recap(c, rec, e.getMessage()));
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
                c.redirect("/menus");
            }
        });

        r.get("/qr", ETUDIANT, c -> c.html(200, EtudiantView.qr(c, maReservation(c))));
        r.get("/qr.svg", ETUDIANT, c -> {
            ResaLigne res = maReservation(c);
            if (res.entreeValidee()) throw new BusinessException("Entrée déjà validée : le QR code n'est plus utilisable");
            c.envoyer(200, "image/svg+xml", ma.emi.emiam.service.QrService.svg(ma.emi.emiam.service.QrService.urlControle(res.codeQr())).getBytes(java.nio.charset.StandardCharsets.UTF_8), null);
        });

        r.get("/reservations", ETUDIANT, c -> c.html(200, EtudiantView.reservations(c, ReservationService.mesReservations(c.user.id()))));
        r.get("/annuler", ETUDIANT, c -> {
            ResaLigne res = ReservationService.mesReservations(c.user.id()).stream().filter(x -> x.id() == c.qLong("id", -1)).findFirst().orElse(null);
            if (res == null) throw new ma.emi.emiam.service.AccesRefuseException();
            if (!ReservationService.annulable(res, Maroc.now())) {
                c.flash("error", "Annulation impossible : le délai limite est dépassé ou la réservation est déjà annulée.");
                c.redirect("/reservations");
                return;
            }
            c.html(200, EtudiantView.confirmerAnnulation(c, res));
        });
        r.post("/annuler", ETUDIANT, c -> {
            try {
                ResaLigne res = CancellationService.annuler(c.user.id(), c.fLong("id", -1));
                c.flash("success", "Réservation " + res.numero() + " annulée : " + Fmt.dh(res.prix()) + " ont été remboursés sur votre solde.");
            } catch (ma.emi.emiam.service.AccesRefuseException e) {
                throw e;
            } catch (BusinessException e) {
                c.flash("error", e.getMessage());
            }
            c.redirect("/reservations");
        });
    }
}
