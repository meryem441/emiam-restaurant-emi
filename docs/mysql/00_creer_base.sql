-- À exécuter UNE fois en administrateur MySQL :  mysql -u root -p < docs/mysql/00_creer_base.sql
-- Crée la base « emiam » et l'utilisateur de l'application (identifiants à retrouver dans config/emiam.properties).
CREATE DATABASE IF NOT EXISTS emiam CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'emiam'@'localhost' IDENTIFIED BY 'emiam';
CREATE USER IF NOT EXISTS 'emiam'@'127.0.0.1' IDENTIFIED BY 'emiam';
GRANT ALL PRIVILEGES ON emiam.* TO 'emiam'@'localhost';
GRANT ALL PRIVILEGES ON emiam.* TO 'emiam'@'127.0.0.1';
FLUSH PRIVILEGES;
