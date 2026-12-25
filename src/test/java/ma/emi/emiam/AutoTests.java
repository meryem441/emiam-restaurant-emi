package ma.emi.emiam;

import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Service;
import ma.emi.emiam.model.StatutRecharge;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MenuRepository;
import ma.emi.emiam.repository.MiscRepository;
import ma.emi.emiam.repository.Schema;
import ma.emi.emiam.repository.Sql;
import ma.emi.emiam.repository.TransactionRepository;
import ma.emi.emiam.repository.UserRepository;
import ma.emi.emiam.service.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests automatiques des règles de gestion (solde, recharge, réservation, annulation, concurrence, pannes), sans JUnit :
 * lancer avec tests.sh / tests.bat. Utilisent une base H2 en mémoire, ou la base indiquée par -Demiam.test.db.url=... (base VIDE !).
 */
public final class AutoTests {
    static int ok = 0, ko = 0;
    static int seq = 0;
    static final String CARTE_OK = "4242 4242 4242 4242";

    static void verif(String nom, boolean cond) {
        if (cond) { ok++; System.out.println("  OK    " + nom); }
        else { ko++; System.out.println("  ECHEC " + nom); }
    }

    static String message(Runnable r) {
        try { r.run(); return null; } catch (BusinessException e) { return e.getMessage(); }
    }

    static BigDecimal bd(String s) { return new BigDecimal(s); }

    static long etudiant(String nom, String solde) {
        int n = ++seq;
        PasswordHasher.Hache h = PasswordHasher.hacher("Motdepasse1");
        long id = Database.get().tx(c -> UserRepository.creer(c, nom, "Test", "u" + n + "@emi.ac.ma", "ID" + n, h.hash(), h.sel(), Role.ETUDIANT, true, Maroc.now()));
        if (!solde.equals("0")) Database.get().tx(c -> Ledger.appliquer(c, id, bd(solde), ma.emi.emiam.model.TypeOp.AJUSTEMENT, "Ajustement par Test : départ", "Test", null, null, false));
        return id;
    }

    static BigDecimal solde(long id) { return BalanceService.solde(id); }

    static long menu(LocalDate d, Service s, String prix, int places) {
        long id = Database.get().tx(c -> MenuRepository.inserer(c, d, s, "Menu de test", bd(prix), places, s.debutParDefaut, null, null));
        Database.get().tx(c -> { MenuRepository.majEtat(c, id, true); return null; });
        return id;
    }

    static int nbReservations(long menuId) { return MenuService.parId(menuId).reservees(); }

    static int nbMails(String email) { return Database.get().tx(c -> MiscRepository.nombreMails(c, email)); }

    public static void main(String[] args) throws Exception {
        PasswordHasher.iterations = 1000;
        String url = System.getProperty("emiam.test.db.url", "jdbc:h2:mem:emiamtest;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
        Database db = Database.init(url, System.getProperty("emiam.test.db.user", "sa"), System.getProperty("emiam.test.db.password", ""));
        Schema.creer(db);
        Params.charger(db);
        System.out.println("Base de test : " + db.dialect + " " + url.replaceAll("password=[^;&]*", "password=***"));
        LocalDate j3 = Maroc.today().plusDays(3);

        System.out.println("== F01/F02 : comptes, mots de passe, blocage");
        verif("mot de passe : 8 caractères, une lettre et un chiffre", AuthService.mdpValide("abcdefg1") && !AuthService.mdpValide("abcdefgh") && !AuthService.mdpValide("12345678") && !AuthService.mdpValide("abc1"));
        PasswordHasher.Hache h1 = PasswordHasher.hacher("Memecode1"), h2 = PasswordHasher.hacher("Memecode1");
        verif("deux comptes avec le même mot de passe ont des hachés différents", !h1.hash().equals(h2.hash()) && !h1.hash().contains("Memecode1"));
        verif("vérification du mot de passe haché", PasswordHasher.verifier("Memecode1", h1.hash(), h1.sel()) && !PasswordHasher.verifier("Autre1234", h1.hash(), h1.sel()));
        boolean conf = AuthService.inscrire("Dupont", "Léa", "Lea@EMI.ac.ma", "e1234", "Secret2026");
        verif("inscription : confirmation d'email requise", conf);
        verif("email déjà utilisé refusé (insensible à la casse)", "Cet email est déjà utilisé".equals(message(() -> AuthService.inscrire("X", "Y", "lea@emi.ac.ma", "zz", "Secret2026"))));
        verif("identifiant déjà utilisé refusé", "Cet identifiant est déjà utilisé".equals(message(() -> AuthService.inscrire("X", "Y", "autre@emi.ac.ma", "E1234", "Secret2026"))));
        verif("connexion refusée avant confirmation", message(() -> AuthService.connecter("lea@emi.ac.ma", "Secret2026")).contains("Confirmez"));
        long uid = etudiant("Bloque", "0");
        String em = "u" + seq + "@emi.ac.ma";
        String m1 = message(() -> AuthService.connecter(em, "faux1234")), m2 = message(() -> AuthService.connecter("nobody@emi.ac.ma", "faux1234"));
        verif("même message pour mot de passe faux et email inconnu", m1.equals(m2));
        for (int i = 0; i < 4; i++) message(() -> AuthService.connecter(em, "faux1234"));
        verif("6e essai refusé même avec le bon mot de passe (compte bloqué)", message(() -> AuthService.connecter(em, "Motdepasse1")).contains("bloqué"));
        Maroc.decaler(16 * 60);
        verif("après 15 minutes le bon mot de passe est accepté", message(() -> AuthService.connecter(em, "Motdepasse1")) == null);
        Maroc.decaler(0);

        System.out.println("== F04/F05 : recharge simulée");
        long a = etudiant("Recharge", "0");
        verif("montants hors limites refusés (19,99 ; 500,01 ; -5 ; 0)", message(() -> RechargeService.validerMontant("19,99", BigDecimal.ZERO)) != null && message(() -> RechargeService.validerMontant("500,01", BigDecimal.ZERO)) != null
            && message(() -> RechargeService.validerMontant("-5", BigDecimal.ZERO)) != null && message(() -> RechargeService.validerMontant("0", BigDecimal.ZERO)) != null);
        verif("montants limites acceptés (20 et 500)", message(() -> RechargeService.validerMontant("20", BigDecimal.ZERO)) == null && message(() -> RechargeService.validerMontant("500", BigDecimal.ZERO)) == null);
        verif("recharge qui ferait dépasser 1 000 DH refusée", message(() -> RechargeService.validerMontant("500", bd("600"))).contains("dépasser"));
        var r1 = RechargeService.recharger(a, "50", CARTE_OK, "12/30", "123", "jeton000000000001");
        verif("carte acceptée : statut réussie, solde 50,00", r1.statut() == StatutRecharge.REUSSIE && solde(a).compareTo(bd("50")) == 0);
        var r2 = RechargeService.recharger(a, "50", "4000 0000 0000 0002", "12/30", "123", "jeton000000000002");
        verif("carte refusée : statut échouée, solde inchangé", r2.statut() == StatutRecharge.ECHOUEE && solde(a).compareTo(bd("50")) == 0);
        var r3 = RechargeService.recharger(a, "50", "4000 0000 0000 0341", "12/30", "123", "jeton000000000003");
        verif("paiement abandonné : statut annulée, solde inchangé", r3.statut() == StatutRecharge.ANNULEE && solde(a).compareTo(bd("50")) == 0);
        var r4 = RechargeService.recharger(a, "50", "4000 0000 0000 0259", "12/30", "123", "jeton000000000004");
        verif("paiement non finalisé : en attente, solde inchangé", r4.statut() == StatutRecharge.EN_ATTENTE && solde(a).compareTo(bd("50")) == 0);
        Maroc.decaler(31 * 60);
        RechargeService.expirerRechargesEnAttente();
        Maroc.decaler(0);
        var apres = Database.get().tx(c -> TransactionRepository.rechargeParId(c, r4.rechargeId()));
        verif("recharge en attente depuis plus de 30 minutes : passe à échouée, solde inchangé", apres.statut() == StatutRecharge.ECHOUEE && solde(a).compareTo(bd("50")) == 0);
        String doublon = message(() -> RechargeService.recharger(a, "50", CARTE_OK, "12/30", "123", "jeton000000000001"));
        verif("même jeton rejoué : refusé, un seul crédit", doublon != null && solde(a).compareTo(bd("50")) == 0);
        long b = etudiant("DoubleClic", "0");
        CountDownLatch top = new CountDownLatch(1);
        AtomicInteger reussis = new AtomicInteger();
        List<Thread> ts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Thread t = new Thread(() -> {
                try { top.await(); RechargeService.recharger(b, "100", CARTE_OK, "12/30", "123", "jetonparallele0001"); reussis.incrementAndGet(); } catch (RuntimeException | InterruptedException e) { /* refus attendu */ }
            });
            ts.add(t); t.start();
        }
        top.countDown();
        for (Thread t : ts) t.join();
        verif("4 envois simultanés du même formulaire : un seul crédit", reussis.get() == 1 && solde(b).compareTo(bd("100")) == 0);
        Faults.panneApresCredit = true;
        long pc = etudiant("PanneRecharge", "0");
        try { RechargeService.recharger(pc, "50", CARTE_OK, "12/30", "123", "jetonpanne00000001"); } catch (IllegalStateException e) { /* panne simulée */ }
        Faults.panneApresCredit = false;
        verif("panne au milieu d'une recharge : solde inchangé et aucune opération partielle", solde(pc).signum() == 0 && AdminService.verifierSoldes().isEmpty());

        System.out.println("== F08/F09 : menus");
        long mid = menu(j3, Service.DEJEUNER, "15.00", 3);
        verif("second menu même date et service refusé", message(() -> MenuService.creer("Régisseur", new MenuService.Saisie(j3.toString(), "DEJEUNER", "Autre", "10", "5", "12:30", "", ""))).contains("existe déjà"));
        verif("prix nul, négatif ou à 3 décimales refusé", message(() -> MenuService.creer("R", new MenuService.Saisie(j3.plusDays(1).toString(), "DINER", "x", "0", "5", "19:30", "", ""))) != null
            && message(() -> MenuService.creer("R", new MenuService.Saisie(j3.plusDays(1).toString(), "DINER", "x", "-1", "5", "19:30", "", ""))) != null
            && message(() -> MenuService.creer("R", new MenuService.Saisie(j3.plusDays(1).toString(), "DINER", "x", "12,345", "5", "19:30", "", ""))) != null);
        verif("0 place refusé", message(() -> MenuService.creer("R", new MenuService.Saisie(j3.plusDays(1).toString(), "DINER", "x", "10", "0", "19:30", "", ""))) != null);
        verif("date passée refusée à la création", message(() -> MenuService.creer("R", new MenuService.Saisie(Maroc.today().minusDays(1).toString(), "DINER", "x", "10", "5", "19:30", "", ""))) != null);

        System.out.println("== F12/F13/F15 : réservation et annulation");
        long e1 = etudiant("Reserve", "100");
        var cf = ReservationService.reserver(e1, mid);
        verif("réservation : solde débité de 15,00 DH", solde(e1).compareTo(bd("85")) == 0 && cf.reservation().numero().startsWith("R-"));
        verif("service déjà réservé refusé", message(() -> ReservationService.reserver(e1, mid)).contains("déjà réservé"));
        verif("prix non modifiable après une réservation", message(() -> MenuService.modifier("R", mid, new MenuService.Saisie("", "", "Menu de test", "20", "3", "12:30", "", ""))).contains("Le prix"));
        verif("places non réductibles sous le nombre de réservations", message(() -> MenuService.modifier("R", mid, new MenuService.Saisie("", "", "Menu de test", "15", "0", "12:30", "", ""))) != null);
        verif("menu non supprimable avec une réservation confirmée", message(() -> MenuService.supprimer("R", mid)).contains("réservations confirmées"));
        MenuService.modifier("R", mid, new MenuService.Saisie("", "", "Menu de test modifié", "15", "3", "12:30", "36", ""));
        verif("délai propre au menu (36 h) l'emporte sur la valeur par défaut", MenuService.limiteReservation(MenuService.parId(mid)).equals(j3.atTime(12, 30).minusHours(36)));
        long pauvre = etudiant("Pauvre", "10");
        try { ReservationService.reserver(pauvre, mid); verif("solde insuffisant refusé", false); }
        catch (SoldeInsuffisantException e) { verif("solde insuffisant : « Il vous manque 5,00 DH », rien n'est débité", e.getMessage().equals("Il vous manque 5,00 DH") && solde(pauvre).compareTo(bd("10")) == 0 && nbReservations(mid) == 1); }
        ResaLigne res = ReservationService.mesReservations(e1).get(0);
        CancellationService.annuler(e1, res.id());
        verif("annulation : remboursement total et place libérée", solde(e1).compareTo(bd("100")) == 0 && nbReservations(mid) == 0);
        verif("une réservation annulée ne peut pas être réactivée ni annulée deux fois", message(() -> CancellationService.annuler(e1, res.id())).contains("déjà annulée"));
        verif("annuler la réservation d'un autre étudiant : accès refusé", ReservationService.reserver(e1, mid) != null && refuse(() -> CancellationService.annuler(pauvre, ReservationService.mesReservations(e1).get(0).id())));
        long proche = menu(Maroc.today().plusDays(1), Service.PETIT_DEJEUNER, "8.00", 5);
        long tardif = Database.get().tx(c -> MenuRepository.inserer(c, Maroc.today(), Service.DINER, "Ce soir", bd("12.50"), 5, Maroc.now().toLocalTime().plusHours(1).withNano(0), null, null));
        Database.get().tx(c -> { MenuRepository.majEtat(c, tardif, true); return null; });
        verif("réservation fermée si le délai de 12 h est dépassé", message(() -> ReservationService.reserver(e1, tardif)).contains("fermées"));
        verif("menu brouillon non réservable", message(() -> { long br = Database.get().tx(c -> MenuRepository.inserer(c, j3.plusDays(2), Service.DINER, "Brouillon", bd("9"), 5, Service.DINER.debutParDefaut, null, null)); ReservationService.reserver(e1, br); }) != null);
        // annulation hors délai : on avance l'horloge de 3 jours
        long hd = menu(j3.plusDays(5), Service.DINER, "12.50", 5);
        ReservationService.reserver(e1, hd);
        Maroc.decaler(8L * 24 * 3600 + 12 * 3600);
        String hors = message(() -> CancellationService.annuler(e1, ReservationService.mesReservations(e1).stream().filter(x -> x.menuId() == hd).findFirst().get().id()));
        Maroc.decaler(0);
        verif("annulation hors délai refusée", hors != null && hors.contains("délai"));

        System.out.println("== F12 : concurrence sur la dernière place");
        long derniere = menu(j3.plusDays(1), Service.DEJEUNER, "10.00", 1);
        int n = 8;
        long[] users = new long[n];
        for (int i = 0; i < n; i++) users[i] = etudiant("Concurrent" + i, "100");
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger succes = new AtomicInteger(), refus = new AtomicInteger();
        List<Thread> th = new ArrayList<>();
        for (long u : users) {
            Thread t = new Thread(() -> { try { go.await(); ReservationService.reserver(u, derniere); succes.incrementAndGet(); } catch (BusinessException e) { refus.incrementAndGet(); } catch (InterruptedException e) { } });
            th.add(t); t.start();
        }
        go.countDown();
        for (Thread t : th) t.join();
        BigDecimal debites = BigDecimal.ZERO;
        for (long u : users) debites = debites.add(bd("100").subtract(solde(u)));
        verif("8 étudiants, 1 place : un seul réussit", succes.get() == 1 && refus.get() == n - 1 && nbReservations(derniere) == 1);
        verif("un seul débit de 10,00 DH pour l'ensemble des étudiants", debites.compareTo(bd("10")) == 0);

        System.out.println("== RG4 / NF13 : pannes simulées (aucune opération partielle)");
        long p = etudiant("Panne", "100");
        long mp = menu(j3.plusDays(2), Service.PETIT_DEJEUNER, "8.00", 5);
        Faults.panneApresDebit = true;
        try { ReservationService.reserver(p, mp); } catch (IllegalStateException e) { /* panne simulée */ }
        Faults.panneApresDebit = false;
        verif("panne pendant la réservation : ni débit seul, ni réservation seule", solde(p).compareTo(bd("100")) == 0 && nbReservations(mp) == 0);
        ReservationService.reserver(p, mp);
        Faults.panneApresRemboursement = true;
        try { CancellationService.annuler(p, ReservationService.mesReservations(p).get(0).id()); } catch (IllegalStateException e) { /* panne simulée */ }
        Faults.panneApresRemboursement = false;
        verif("panne pendant l'annulation : ni remboursement seul, ni statut seul", solde(p).compareTo(bd("92")) == 0 && nbReservations(mp) == 1);

        System.out.println("== F10 : retrait d'un menu avec réservations");
        long q1 = etudiant("Retrait1", "50"), q2 = etudiant("Retrait2", "50");
        long mr = menu(j3.plusDays(4), Service.DEJEUNER, "15.00", 5);
        ReservationService.reserver(q1, mr); ReservationService.reserver(q2, mr);
        int nb = MenuService.retirer("Régisseur", mr);
        verif("menu retiré : 2 réservations remboursées, soldes exacts", nb == 2 && solde(q1).compareTo(bd("50")) == 0 && solde(q2).compareTo(bd("50")) == 0 && nbReservations(mr) == 0);
        verif("l'étudiant est prévenu par email du remboursement", nbMails("u" + (seq - 1) + "@emi.ac.ma") >= 1);
        Faults.panneApresRemboursement = true;
        MenuService.publier("R", mr);
        ReservationService.reserver(q1, mr);
        try { MenuService.retirer("R", mr); } catch (IllegalStateException e) { }
        Faults.panneApresRemboursement = false;
        verif("panne pendant le retrait : tout ou rien", solde(q1).compareTo(bd("35")) == 0 && nbReservations(mr) == 1);

        System.out.println("== F23 : un échec d'envoi d'email n'annule pas l'opération");
        Params.modifier("email_panne_simulee", "true", "test");
        long em1 = etudiant("EmailPanne", "100");
        ReservationService.reserver(em1, menu(j3.plusDays(6), Service.DINER, "12.50", 5));
        Params.modifier("email_panne_simulee", "false", "test");
        verif("réservation valide malgré la panne d'envoi", solde(em1).compareTo(bd("87.50")) == 0);
        verif("l'échec d'envoi est écrit dans le journal", Journal.recents(50).stream().anyMatch(x -> x.evenement().equals("EMAIL_ECHEC")));

        System.out.println("== F25/F30 : ajustement et alerte de solde faible");
        Utilisateur rg = new Utilisateur(0, "Idrissi", "Karim", "r@emi.ac.ma", "R1", Role.REGISSEUR, BigDecimal.ZERO, true, true, true, false);
        long s30 = etudiant("Alerte", "100");
        String mailS30 = "u" + seq + "@emi.ac.ma";
        verif("ajustement : motif vide refusé", message(() -> AdjustmentService.ajuster(rg, s30, true, "10", " ")).contains("motif"));
        verif("ajustement : retrait supérieur au solde refusé", message(() -> AdjustmentService.ajuster(rg, s30, false, "500", "test")) != null);
        verif("ajustement : solde maximum dépassé refusé", message(() -> AdjustmentService.ajuster(rg, s30, true, "950", "test")).contains("dépasser"));
        AdjustmentService.ajuster(rg, s30, false, "60", "Correction d'erreur de caisse");
        verif("solde de 40 DH : pas encore sous le seuil de 30 DH, pas d'alerte", nbMails(mailS30) == 0);
        AdjustmentService.ajuster(rg, s30, false, "20", "Correction 2");
        AdjustmentService.ajuster(rg, s30, false, "5", "Correction 3");
        verif("alerte de solde faible : un seul email tant que le solde reste sous 30 DH", nbMails(mailS30) == 1 && solde(s30).compareTo(bd("15")) == 0);
        AdjustmentService.ajuster(rg, s30, true, "100", "Recharge espèces");
        AdjustmentService.ajuster(rg, s30, false, "100", "Nouvelle baisse");
        verif("nouvelle alerte quand le solde repasse sous le seuil après être monté", nbMails(mailS30) == 2);
        verif("l'ajustement est visible dans l'historique avec le nom du régisseur et le motif", BalanceService.historique(s30, "AJUSTEMENT", null, null).stream().anyMatch(l -> l.description().contains("Idrissi") && l.description().contains("Recharge espèces")));

        System.out.println("== F03 : rôles, désactivation, dernier administrateur");
        PasswordHasher.Hache ha = PasswordHasher.hacher("Admin2026x");
        long adm = Database.get().tx(c -> UserRepository.creer(c, "Admin", "Un", "adm@emi.ac.ma", "ADM", ha.hash(), ha.sel(), Role.ADMINISTRATEUR, true, Maroc.now()));
        verif("le dernier administrateur ne peut pas être désactivé", message(() -> AdminService.changerActif("A", adm, false)).contains("dernier administrateur"));
        verif("le dernier administrateur ne peut pas changer de rôle", message(() -> AdminService.changerRole("A", adm, Role.ETUDIANT)).contains("dernier administrateur"));
        AdminService.creerRegisseur("A", "Reg", "Un", "reg@emi.ac.ma", "REG", "Regisseur1");
        AdminService.changerActif("A", Database.get().tx(c -> UserRepository.parEmail(c, "reg@emi.ac.ma")).id(), false);
        verif("un compte désactivé ne peut plus se connecter", message(() -> AuthService.connecter("reg@emi.ac.ma", "Regisseur1")).contains("désactivé"));
        AdminService.anonymiser("A", pauvre);
        verif("compte anonymisé : historique financier conservé", BalanceService.historique(pauvre, null, null, null).size() >= 1 && AdminService.parId(pauvre).nom().equals("Anonyme"));

        System.out.println("== F20 : réinitialisation du mot de passe");
        long rs = etudiant("Reset", "0");
        String emReset = "u" + seq + "@emi.ac.ma";
        AuthService.demanderReinitialisation(emReset);
        String corps = Database.get().tx(c -> MiscRepository.mails(c, 1)).get(0).corps();
        String jeton = corps.replaceAll("(?s).*token=([0-9a-f]+).*", "$1");
        verif("lien envoyé par email", jeton.length() == 64);
        verif("mot de passe faible refusé sans consommer le lien", message(() -> AuthService.reinitialiser(jeton, "court")) != null && AuthService.jetonResetValide(jeton));
        long concerne = AuthService.reinitialiser(jeton, "Nouveau2026");
        verif("nouveau mot de passe fonctionnel", concerne == rs && message(() -> AuthService.connecter(emReset, "Nouveau2026")) == null);
        verif("lien utilisable une seule fois", message(() -> AuthService.reinitialiser(jeton, "Encore2026x")) != null);
        AuthService.demanderReinitialisation(emReset);
        String j2 = Database.get().tx(c -> MiscRepository.mails(c, 1)).get(0).corps().replaceAll("(?s).*token=([0-9a-f]+).*", "$1");
        Maroc.decaler(61 * 60);
        verif("lien expiré après 1 heure", message(() -> AuthService.reinitialiser(j2, "Encore2026x")) != null);
        Maroc.decaler(0);

        System.out.println("== F07/F31/F22 : historique, exports, reçu");
        verif("historique : filtre par type", BalanceService.historique(a, "RECHARGE", null, null).size() == 4 && BalanceService.historique(a, "REPAS", null, null).isEmpty());
        verif("historique : de la plus récente à la plus ancienne", BalanceService.historique(e1, null, null, null).get(0).date().compareTo(BalanceService.historique(e1, null, null, null).get(1).date()) >= 0);
        var fx = ExportService.reservations(Maroc.today(), Maroc.today().plusDays(30), "xlsx");
        var fp = ExportService.recharges(Maroc.today(), Maroc.today(), "pdf");
        verif("export Excel (.xlsx) généré", fx != null && fx.donnees()[0] == 'P' && fx.donnees()[1] == 'K');
        verif("export PDF généré", fp != null && new String(fp.donnees(), 0, 4).equals("%PDF"));
        verif("période sans donnée : aucun fichier", ExportService.reservations(LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 31), "pdf") == null);
        long rid = r1.rechargeId();
        verif("reçu : accessible seulement à son propriétaire", RechargeService.recu(a, rid).operation().montant().compareTo(bd("50")) == 0 && refuse(() -> RechargeService.recu(b, rid)));
        verif("reçu PDF généré", new String(ExportService.recuPdf(RechargeService.recu(a, rid)), 0, 4).equals("%PDF"));

        System.out.println("== QR code et contrôle à l'entrée");
        Utilisateur ctrl = new Utilisateur(0, "Idrissi", "Karim", "r@emi.ac.ma", "R1", Role.REGISSEUR, BigDecimal.ZERO, true, true, true, false);
        long qe = etudiant("QrEtudiant", "100");
        long mq = Database.get().tx(c -> MenuRepository.inserer(c, Maroc.today(), Service.DEJEUNER, "Menu du jour", bd("15"), 10, Maroc.now().toLocalTime().withNano(0).plusMinutes(20), 0, 0));
        Database.get().tx(c -> { MenuRepository.majEtat(c, mq, true); return null; });
        ResaLigne rq = ReservationService.reserver(qe, mq).reservation();
        verif("chaque réservation reçoit un code QR aléatoire de 32 caractères", rq.codeQr() != null && rq.codeQr().matches("[0-9a-f]{32}"));
        String svg = QrService.svg(QrService.urlControle(rq.codeQr()));
        verif("QR code généré (image SVG)", svg.startsWith("<svg") && svg.contains("<path"));
        verif("le code est extrait d'une adresse complète comme d'un code seul", rq.codeQr().equals(ControleService.extraireCode(QrService.urlControle(rq.codeQr()))) && rq.codeQr().equals(ControleService.extraireCode(" " + rq.codeQr().toUpperCase() + " ")));
        verif("QR inconnu refusé", ControleService.validerEntree(ctrl, "0".repeat(32)).etat() == ControleService.Etat.INCONNU && ControleService.verifier("n'importe quoi").etat() == ControleService.Etat.INCONNU);
        verif("réservation du jour, dans la fenêtre : valide", ControleService.verifier(rq.codeQr()).ok());
        verif("vérifier ne valide pas l'entrée (lecture seule)", ControleService.verifier(rq.codeQr()).ok() && !ReservationService.mesReservations(qe).get(0).entreeValidee());
        AtomicInteger valides = new AtomicInteger();
        CountDownLatch dep = new CountDownLatch(1);
        List<Thread> sc = new ArrayList<>();
        for (int i = 0; i < 4; i++) { Thread t = new Thread(() -> { try { dep.await(); if (ControleService.validerEntree(ctrl, rq.codeQr()).ok()) valides.incrementAndGet(); } catch (InterruptedException e) { } }); sc.add(t); t.start(); }
        dep.countDown();
        for (Thread t : sc) t.join();
        verif("4 scans simultanés du même QR : une seule entrée validée", valides.get() == 1);
        verif("second scan : « déjà utilisé »", ControleService.validerEntree(ctrl, rq.codeQr()).etat() == ControleService.Etat.DEJA_UTILISE);
        verif("réservation utilisée : annulation refusée", message(() -> CancellationService.annuler(qe, rq.id())).contains("déjà été utilisée"));
        long qe2 = etudiant("QrEtudiant2", "100");
        ResaLigne rq2 = ReservationService.reserver(qe2, mq).reservation();
        CancellationService.annuler(qe2, rq2.id());
        verif("réservation annulée : entrée refusée", ControleService.validerEntree(ctrl, rq2.codeQr()).etat() == ControleService.Etat.ANNULEE);
        long qe3 = etudiant("QrEtudiant3", "100");
        ResaLigne rq3 = ReservationService.reserver(qe3, menu(Maroc.today().plusDays(9), Service.DEJEUNER, "15", 5)).reservation();
        verif("réservation d'un autre jour : entrée refusée", ControleService.validerEntree(ctrl, rq3.codeQr()).etat() == ControleService.Etat.AUTRE_JOUR);
        long qe4 = etudiant("QrEtudiant4", "100");
        ResaLigne rq4 = ReservationService.reserver(qe4, mq).reservation();
        Params.modifier("controle_avant_min", "5", "test");
        verif("avant l'ouverture du contrôle : « trop tôt »", ControleService.verifier(rq4.codeQr()).etat() == ControleService.Etat.TROP_TOT);
        Params.modifier("controle_avant_min", "60", "test");
        verif("dans la fenêtre du contrôle (réglable) : valide", ControleService.verifier(rq4.codeQr()).ok());
        verif("l'entrée est tracée dans le journal", Journal.recents(100).stream().anyMatch(x -> x.evenement().equals("ENTREE_VALIDEE")));

        System.out.println("== NF14 : le solde de chaque compte est égal au total de ses opérations");
        var ecarts = AdminService.verifierSoldes();
        verif("0 écart de solde après tous les scénarios", ecarts.isEmpty());
        verif("aucun solde négatif", Database.get().tx(c -> Sql.one(c, "SELECT COUNT(*) FROM utilisateurs WHERE solde < 0", r -> r.getInt(1))) == 0);
        verif("aucun numéro de carte enregistré dans la base", Database.get().tx(c -> Sql.one(c, "SELECT COUNT(*) FROM recharges WHERE detail LIKE '%4242%' OR jeton LIKE '%4242%'", r -> r.getInt(1))) == 0);

        System.out.println("\nRésultat : " + ok + " réussis, " + ko + " échecs");
        System.exit(ko == 0 ? 0 : 1);
    }

    static boolean refuse(Runnable r) {
        try { r.run(); return false; } catch (AccesRefuseException e) { return true; }
    }
}
