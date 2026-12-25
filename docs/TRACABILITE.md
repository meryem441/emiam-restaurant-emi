# Traçabilité : cahier des charges -> code -> tests

Tests : **A** = `AutoTests` (src/test), **H** = `tests/smoke_http.py` (parcours HTTP).

| Exigence | Réalisation (classes principales) | Tests |
|---|---|---|
| F01 inscription, email de confirmation | AuthService.inscrire/confirmer, EmailService | A, H |
| F02 connexion, blocage, inactivité, message générique | AuthService.connecter, SessionStore, Router | A, H |
| F03 trois rôles, accès refusé, dernier administrateur | Router (droits par route), AdminService | A, H |
| F04 recharge par carte, un seul crédit | RechargeService, PaiementSimule, jeton unique par tentative | A, H |
| F05 statuts en attente/réussie/échouée/annulée, expiration | RechargeService, Maintenance | A, H |
| F06 solde sur chaque page, erreur jamais « 0,00 DH » | Layout, BalanceService | H |
| F07 historique filtré, lecture seule | BalanceService, TransactionRepository | A, H |
| F08 menus (un par date et service, brouillon, date passée) | MenuService, MenuRepository | A, H |
| F09 prix, places, délais propres | MenuService | A |
| F10 retrait d'un menu avec remboursement | MenuService.retirer | A, H |
| F11 menus des 7 jours, états | MenuService.menusDuJour, EtudiantView | H |
| F12 réservation (5 vérifications, dernière place) | ReservationService, verrous SQL FOR UPDATE | A (8 threads), H |
| F13 solde insuffisant | SoldeInsuffisantException | A, H |
| F14 réservations à venir / passées | ReservationService, EtudiantView | H |
| F15 annulation et remboursement | CancellationService | A, H |
| F16 tableau de bord (+ colonne « Entrée ») | StatsService, RegisseurView | H |
| F20 mot de passe oublié | AuthService | A, H |
| F21 profil | ProfileService | H |
| F22 reçu PDF | ExportService.recuPdf, PdfWriter | A, H |
| F23 emails de réservation/annulation, échec sans effet | EmailService | A, H |
| F24 liste des étudiants | AdminService.etudiants | H |
| F25 ajustement avec motif | AdjustmentService | A, H |
| F30 alerte de solde faible | Ledger (drapeau « alerte envoyée »), EmailService | A |
| F31 export Excel / PDF | ExportService, XlsxWriter, PdfWriter | A, H |
| QR code par réservation (demande de l'encadrante) | QrService (ZXing), ReservationRepository (code_qr aléatoire), EtudiantController /qr | A, H (décodage) |
| Contrôle à l'entrée par QR, un seul passage | ControleService, RegisseurController /regisseur/controle | A (4 scans simultanés), H |
| RG1 solde jamais négatif | Ledger + CHECK SQL | A |
| RG2 opérations immuables, solde = total des opérations | Ledger, TransactionRepository (aucun UPDATE/DELETE) | A, H (« 0 écart ») |
| RG3 prix payé figé | ReservationService (prix_paye) | A |
| RG4 tout ou rien | Database.tx (transaction), Faults (pannes simulées) | A |
| RG5 heure du Maroc | Maroc | A |
| NF07 interface en français | Vues | H |
| NF09 mots de passe hachés, pas de carte stockée | PasswordHasher, PaiementSimule | A |
| NF10 droits vérifiés côté serveur | Router.verifier | H |
| NF11 requêtes paramétrées, texte échappé | Sql, Html.esc | (relecture du code) |
| NF12 journal | Journal | H |
| NF13 panne sans opération partielle | Faults + transactions | A |
| NF14 solde = total des opérations | AdminService.verifierSoldes, page Vérification | A, H |
| NF15 sauvegarde | Maintenance (H2) | — |
| NF16 anonymisation | AdminService.anonymiser | A |
| NF17/NF18 couches, README, tests des règles | structure du projet | A |
| NF19 paramètres modifiables sans code | Params, pages Paramètres | H |
| NF01-NF06, NF08 | — (non mesurés, voir README §6) | — |
