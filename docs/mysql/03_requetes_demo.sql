-- Requêtes à montrer à la professeure :  mysql -u emiam -p emiam < docs/mysql/03_requetes_demo.sql
USE emiam;

-- 1. Les comptes par rôle
SELECT role_nom, COUNT(*) AS nombre FROM utilisateurs GROUP BY role_nom;

-- 2. Les 10 étudiants au plus gros solde
SELECT identifiant, nom, prenom, solde FROM utilisateurs WHERE role_nom = 'ETUDIANT' ORDER BY solde DESC, nom LIMIT 10;

-- 3. NF14 : le solde de chaque compte doit être égal au total de ses opérations (résultat attendu : 0 ligne)
SELECT u.identifiant, u.solde, COALESCE(SUM(o.montant), 0) AS total_operations
FROM utilisateurs u LEFT JOIN operations o ON o.user_id = u.id
GROUP BY u.id, u.identifiant, u.solde
HAVING u.solde <> COALESCE(SUM(o.montant), 0);

-- 4. Le grand livre : les 15 dernières opérations (jamais modifiées ni supprimées)
SELECT o.date_heure, u.identifiant, o.type_op, o.montant, o.solde_apres, o.description
FROM operations o JOIN utilisateurs u ON u.id = o.user_id ORDER BY o.id DESC LIMIT 15;

-- 5. Les recharges par statut
SELECT statut, COUNT(*) AS nombre, SUM(montant) AS total FROM recharges GROUP BY statut;

-- 6. Les réservations du jour et le contrôle à l'entrée par QR code
SELECT m.service, u.nom, u.prenom, u.identifiant, r.statut, r.code_qr, r.entree_le, r.entree_par
FROM reservations r JOIN menus m ON m.id = r.menu_id JOIN utilisateurs u ON u.id = r.user_id
WHERE m.date_menu = CURDATE() ORDER BY m.heure_debut, u.nom;

-- 7. Taux de remplissage des menus des 7 prochains jours
SELECT m.date_menu, m.service, m.places,
       (SELECT COUNT(*) FROM reservations r WHERE r.menu_id = m.id AND r.statut = 'CONFIRMEE') AS reservees
FROM menus m WHERE m.date_menu BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL 6 DAY) ORDER BY m.date_menu, m.heure_debut;

-- 8. Le journal des actions sensibles
SELECT date_heure, auteur, evenement, details FROM journal ORDER BY id DESC LIMIT 15;
