# Emiam — recharge de la carte et réservation des repas du restaurant de l'EMI

Application web Java du module **Génie Logiciel** (Sara YAZZOUGH, Meryem DAHBI — Pr. Asmaa RETBI, 2026-2027).
Toutes les données sont dans une **base MySQL** (aucun fichier CSV). Chaque réservation a un **QR code** que l'étudiant présente à l'entrée.

## 1. Installation (une seule fois)

1. **JDK 17 ou plus** (adoptium.net, Temurin 21) — cocher « Add to PATH ». Vérifier : `javac -version`.
2. **MySQL Server 8** (dev.mysql.com/downloads/installer, « MySQL Community Server ») — noter le mot de passe `root` choisi.
3. Copier `config/emiam.properties.example` vers `config/emiam.properties`, puis adapter les paramètres de connexion MySQL si nécessaire. Le fichier local `config/emiam.properties` n'est pas suivi par Git.
4. Créer la base et l'utilisateur de l'application :
   * Windows : ouvrir **« MySQL 8.0 Command Line Client »** (menu Démarrer), saisir le mot de passe root, puis :
     `source C:/chemin/vers/emiam/docs/mysql/00_creer_base.sql`   (slashs `/` même sous Windows)
   * Mac / Linux : `mysql -u root -p < docs/mysql/00_creer_base.sql`

   Cela crée la base `emiam` et l'utilisateur `emiam` / mot de passe `emiam` (ce sont les valeurs de `config/emiam.properties`).

## 2. Lancement

```
run.bat           (Windows)          ./run.sh        (Mac / Linux)
```
Ouvrir **http://localhost:8080**. Au premier lancement, l'application **crée les tables dans MySQL**, les 4 comptes de démonstration et les menus des 7 prochains jours (les menus manquants sont recréés à chaque lancement : la démo marche quel que soit le jour).
Pour arrêter : Ctrl+C. Les données restent dans MySQL.

**Voir et manipuler les données** : MySQL Workbench (ou le Command Line Client) → base `emiam` ; `docs/mysql/03_requetes_demo.sql` contient 8 requêtes prêtes pour la présentation (soldes, grand livre, réservations du jour avec entrée QR, taux de remplissage, journal).

Secours sans installer MySQL : mettre en commentaire la ligne `db.url` MySQL et décommenter celle de H2 dans `config/emiam.properties` (même application, base fichier dans `data/`).

## 3. Comptes

| Rôle | Email | Mot de passe |
|---|---|---|
| Étudiant (150 DH) | `etudiant1@emi.ac.ma` | `Etudiant2026` |
| Étudiant (10 DH) | `etudiant2@emi.ac.ma` | `Etudiant2026` |
| Régisseur | `regisseur@emi.ac.ma` | `Regisseur2026` |
| Administrateur | `admin@emi.ac.ma` | `Admin2026` |
| 81 étudiants réels | `prenom.nom@demo.emiam.local` (liste : Régisseur → Étudiants), ex. `anas.abassi@demo.emiam.local` | `Etudiant2026` (le même pour tous) |

Les mots de passe sont hachés (PBKDF2, sel différent par compte) : ils ne sont lisibles nulle part dans la base. Pour changer celui des 81 étudiants, régénérer le script (voir « Questions »).
Cartes de test (paiement simulé) : `4242 4242 4242 4242` accepté · `4000 0000 0000 0002` refusé · `4000 0000 0000 0341` abandonné · `4000 0000 0000 0259` en attente (échoue après 30 min).
Emails : mode capture, lisibles sur **http://localhost:8080/dev/emails** (aucun email réel n'est envoyé).

## 4. QR code d'entrée

* **Étudiant** : Mes réservations → bouton **« Mon QR code »** (sur chaque réservation confirmée à partir du jour du repas). Le QR contient l'adresse `…/regisseur/controle?code=<32 caractères aléatoires>` : impossible à deviner ni à fabriquer.
* **Personnel du restaurant** (compte régisseur) : menu **Contrôle QR**. On scanne le QR avec l'appareil photo du téléphone (la page s'ouvre) ou avec une douchette USB, ou on colle le code ; l'écran affiche le nom, l'identifiant, le service, puis **« Valider l'entrée »**.
* **Règles** : réservation confirmée ; le jour du service ; entre 60 min avant et 180 min après le début (réglable : Régisseur → Paramètres) ; **un seul passage** (second scan : « déjà utilisé », même si deux contrôleurs scannent en même temps) ; réservation annulée ou d'un autre jour : refusée. Une réservation dont l'entrée est validée ne peut plus être annulée. Le tableau de bord du régisseur indique qui est déjà entré, et le journal garde la trace.
* **Scanner avec un téléphone** : le QR contient l'adresse écrite dans `app.base_url` (`config/emiam.properties`). `localhost` ne marche que sur le PC : mettre l'adresse IP du PC (`ipconfig` sous Windows), par exemple `app.base_url=http://192.168.1.20:8080`, relancer, brancher le téléphone sur le même Wi-Fi, autoriser le pare-feu Windows pour Java. Sur le téléphone du contrôleur, ouvrir d'abord `http://192.168.1.20:8080` et se connecter en régisseur, puis scanner (si le QR s'ouvre dans un autre navigateur, il faut s'y connecter aussi).
* Le QR est généré avec la bibliothèque ZXing (`lib/zxing-core`, licence Apache 2.0), en image SVG créée à la demande.

## 5. Scénario de démonstration (≈ 12 minutes)

1. **Inscription / connexion (F01, F02)** : créer un compte `prenom@emi.ac.ma` (mot de passe faible refusé, email déjà utilisé refusé) → ouvrir `/dev/emails`, cliquer le lien de confirmation → se connecter. 5 mauvais mots de passe → compte bloqué 15 min.
2. **Recharge (F04–F07)** : 50 DH carte `4242…` ; carte `…0002` (refus, solde inchangé) ; 19,99 / 501 / -5 DH refusés ; **double clic** sur « Payer » (un seul crédit) ; historique et reçu PDF.
3. **Réservation (F11–F15)** : Menus → Réserver → Confirmer ; étudiant 2 : « Il vous manque X DH » ; Annuler (remboursement) ; dernière place (dîner de demain : 1 place).
4. **QR (nouveau)** : étudiant → Mes réservations → Mon QR code ; régisseur → Contrôle QR → coller le code → Valider l'entrée ; scanner de nouveau : « déjà utilisé ». Pour réserver un repas *du jour* en démo : Régisseur → Menus → Modifier le déjeuner d'aujourd'hui (heure de début dans 30 min, délais 0).
5. **Régisseur (F08–F10, F16, F24, F25, F31)** : tableau de bord ; créer / publier un menu ; **retirer un menu** (remboursement automatique) ; ajuster un solde (motif obligatoire) ; exports Excel / PDF.
6. **Administrateur (F03, NF12, NF14)** : créer un régisseur, désactiver un compte, dernier administrateur protégé ; journal ; **vérification des soldes : 0 écart** ; puis dans MySQL Workbench : `03_requetes_demo.sql`.

## 6. Structure

```
src/main/java/ma/emi/emiam/
  model/  repository/  service/  controller/  view/        (couches du planning)
  service/QrService, ControleService                       (QR code et contrôle à l'entrée)
src/test/java/AutoTests.java     87 vérifications des règles (solde, recharge, réservation, concurrence, pannes simulées, QR)
tests/smoke_http.py              parcours complet par HTTP (89 vérifications, dont décodage du QR)
docs/mysql/                      00 création base · 01 schéma · 02 étudiants réels · 03 requêtes de démonstration
docs/TRACABILITE.md              exigence -> code -> test
```
Tables MySQL : `utilisateurs`, `menus`, `reservations` (avec `code_qr`, `entree_le`, `entree_par`), `recharges`, `operations` (grand livre, jamais modifié ni supprimé), `parametres`, `jetons`, `emails`, `journal`.
Commandes : `build.bat`/`build.sh` (compiler) · `tests.bat`/`tests.sh` (tests des règles, base H2 en mémoire, sans installation).

## 7. Vérifications faites et limites (à connaître avant la démonstration)

* **Testé** : les 87 tests de règles et le parcours HTTP complet (89 vérifications, dont le décodage du QR par OpenCV) ont été passés sur **MySQL 8.0.46 d'Oracle**, ainsi que sur H2, PostgreSQL 16 et MariaDB 10.11 — **sous Linux**. Les scripts `.bat` et MySQL sous Windows n'ont pas pu être essayés.
* **Pilote** : c'est le pilote MariaDB (`lib/`), qui accepte les URL `jdbc:mysql://` ; il fonctionne avec MySQL 8 (mot de passe `caching_sha2_password` inclus, `allowPublicKeyRetrieval=true` dans l'URL).
* **Interface non vue dans un vrai navigateur** : tests par HTTP uniquement. À vérifier à l'œil : affichage mobile, bouton « Paiement en cours... », montants rapides, fenêtres de confirmation (JavaScript). **Le scan réel avec un téléphone n'a pas été essayé** (seul le décodage du QR par logiciel l'a été).
* **Cahier des charges** : il excluait le contrôle de présence (§3.2, RG6 : « le contrôle à l'entrée utilise la liste des réservations »). Le QR d'entrée, demandé ensuite, l'ajoute : **mettre à jour le cahier (périmètre, RG6)** et le backlog.
* **Autres écarts** : pas de Spring Boot (Java pur, aucune dépendance à télécharger) ; hachage PBKDF2 (backlog) et non bcrypt/Argon2 (NF09) ; pas de HTTPS en local (derrière le HTTPS de l'hébergeur, mettre `app.https=true`) ; emails en capture seulement ; domaine de l'école par défaut `emi.ac.ma` (**à vérifier**, modifiable : Administrateur → Paramètres) ; NF01-NF04 (performance, 50 utilisateurs, disponibilité) non mesurés.
* **Sauvegarde** : avec MySQL utiliser `mysqldump -u emiam -pemiam emiam > sauvegarde.sql` (la sauvegarde automatique du bouton ne fonctionne qu'avec H2).
* **Données privées** : le fichier local `docs/mysql/02_etudiants_reels.sql` est exclu par `.gitignore`. N'ajoutez pas de données personnelles d'étudiants au dépôt.
