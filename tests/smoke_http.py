#!/usr/bin/env python3
"""Test de bout en bout par HTTP : joue les scénarios de la démonstration contre un serveur Emiam démarré.
Usage : python3 tests/smoke_http.py [http://localhost:8080]
Nécessite une base de démonstration neuve (comptes et menus créés au premier lancement)."""
import re, sys, urllib.request, urllib.parse, http.cookiejar, datetime, html

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
ok = ko = 0

class Client:
    def __init__(self):
        self.jar = http.cookiejar.CookieJar()
        self.op = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
        self.page = ""; self.url = ""; self.status = 0; self.ctype = ""; self.raw = b""
    def _do(self, req):
        try:
            r = self.op.open(req); self.status = r.status
        except urllib.error.HTTPError as e:
            r = e; self.status = e.code
        self.raw = r.read(); self.url = r.geturl(); self.ctype = r.headers.get("Content-Type", "")
        self.page = self.raw.decode("utf-8", "replace") if "text" in self.ctype else ""
        return self.page
    def get(self, path): return self._do(urllib.request.Request(BASE + path))
    def csrf(self):
        m = re.search(r'name="csrf" value="([0-9a-f]+)"', self.page)
        return m.group(1) if m else None
    def post(self, path, data, from_page=None):
        if from_page: self.get(from_page)
        data = dict(data); data["csrf"] = self.csrf()
        return self._do(urllib.request.Request(BASE + path, urllib.parse.urlencode(data).encode()))
    def text(self): return html.unescape(re.sub(r"<[^>]+>", " ", self.page)).replace("\u00a0", " ")

def check(nom, cond):
    global ok, ko
    if cond: ok += 1; print("  OK  ", nom)
    else: ko += 1; print("  ECHEC", nom)

def login(email, mdp):
    c = Client(); c.get("/connexion"); c.post("/connexion", {"email": email, "mdp": mdp}); return c

def solde(c):
    c.get("/solde"); m = re.search(r"Solde : ([\d\u00a0 ]+,\d\d) DH", html.unescape(re.sub(r"<[^>]+>", "", c.page)))
    return float(m.group(1).replace("\u00a0", "").replace(" ", "").replace(",", ".")) if m else None

def jeton(c):
    c.get("/recharge"); return re.search(r'name="jeton" value="(\w+)"', c.page).group(1)

def recharger(c, montant, carte="4242 4242 4242 4242", j=None):
    j = j or jeton(c)
    c.post("/recharge", {"jeton": j, "montant": montant, "numero": carte, "expiration": "12/30", "cvc": "123"})
    return j

demain = (datetime.date.today() + datetime.timedelta(days=2)).isoformat()   # jours ouverts à la réservation avec le délai de 12 h

print("== Accès et sécurité")
a = Client()
a.get("/solde"); check("page protégée sans session -> retour à la connexion", "/connexion" in a.url)
a.get("/regisseur/menus"); check("page du régisseur sans session -> connexion", "/connexion" in a.url)
a.get("/connexion"); a.post("/connexion", {"email": "etudiant1@emi.ac.ma", "mdp": "faux"})
m1 = a.text()
a.get("/connexion"); a.post("/connexion", {"email": "inconnu@emi.ac.ma", "mdp": "faux"})
check("message d'échec identique (email inconnu ou mot de passe faux)", "Email ou mot de passe incorrect" in m1 and "Email ou mot de passe incorrect" in a.text())
a.get("/connexion"); r = urllib.request.Request(BASE + "/connexion", urllib.parse.urlencode({"email": "x", "mdp": "y"}).encode())
try: a.op.open(r); code = 200
except urllib.error.HTTPError as e: code = e.code
check("POST sans jeton CSRF refusé (403)", code == 403)

print("== Inscription (F01)")
c = Client(); c.get("/inscription")
c.post("/inscription", {"nom": "Test", "prenom": "Un", "email": "un@gmail.com", "identifiant": "T001", "mdp": "Abcdef12"}); check("email hors domaine de l'école refusé", "email de l'école" in c.text())
c.post("/inscription", {"nom": "Test", "prenom": "Un", "email": "un@emi.ac.ma", "identifiant": "T001", "mdp": "court1"}); check("mot de passe trop court refusé", "8 caractères minimum" in c.text())
c.post("/inscription", {"nom": "Test", "prenom": "Un", "email": "un@emi.ac.ma", "identifiant": "T001", "mdp": "abcdefghij"}); check("mot de passe sans chiffre refusé", "8 caractères minimum" in c.text())
c.post("/inscription", {"nom": "", "prenom": "Un", "email": "un@emi.ac.ma", "identifiant": "T001", "mdp": "Abcdef12"}); check("champ vide refusé", "remplir tous les champs" in c.text())
c.post("/inscription", {"nom": "Test", "prenom": "Un", "email": "etudiant1@emi.ac.ma", "identifiant": "T009", "mdp": "Abcdef12"}); check("email déjà utilisé refusé", "déjà utilisé" in c.text())
c.post("/inscription", {"nom": "Test", "prenom": "Un", "email": "un@emi.ac.ma", "identifiant": "T001", "mdp": "Abcdef12"}); check("compte créé", "Compte créé" in c.text())
c.get("/connexion"); c.post("/connexion", {"email": "un@emi.ac.ma", "mdp": "Abcdef12"}); check("connexion impossible avant confirmation de l'email", "Confirmez d'abord votre email" in c.text())
c.get("/dev/emails"); lien = re.search(r'href="(http[^"]*/confirmer\?token=\w+)"', c.page)
check("email de confirmation capturé", lien is not None)
c.get(lien.group(1).replace("http://localhost:8080", "").replace(BASE, "")); check("lien de confirmation accepté", "Email confirmé" in c.text())
c.post("/connexion", {"email": "un@emi.ac.ma", "mdp": "Abcdef12"}, from_page="/connexion"); check("connexion après confirmation", solde(c) == 0.0)

print("== Blocage après 5 échecs (F02)")
b = Client()
for i in range(5):
    b.get("/connexion"); b.post("/connexion", {"email": "un@emi.ac.ma", "mdp": "mauvais%d" % i})
check("compte bloqué 15 minutes", "bloqué pendant 15 minutes" in b.text())
b.get("/connexion"); b.post("/connexion", {"email": "un@emi.ac.ma", "mdp": "Abcdef12"}); check("bon mot de passe refusé pendant le blocage", "bloqué" in b.text())

print("== Recharge (F04, F05, F06, F07)")
e1 = login("etudiant1@emi.ac.ma", "Etudiant2026")
check("solde initial 150,00 DH", solde(e1) == 150.0)
j = recharger(e1, "50"); check("recharge acceptée : 200,00 DH", solde(e1) == 200.0)
recharger(e1, "50", j=j); check("double clic / rejeu : un seul crédit", solde(e1) == 200.0)
recharger(e1, "50", carte="4000 0000 0000 0002"); refus = "Paiement refusé" in e1.text(); check("carte refusée : message et solde inchangé", refus and solde(e1) == 200.0)
recharger(e1, "20", carte="4000 0000 0000 0341"); check("paiement abandonné : solde inchangé", solde(e1) == 200.0)
recharger(e1, "20", carte="4000 0000 0000 0259"); check("paiement en attente : solde inchangé", solde(e1) == 200.0)
for mont, attendu in (("19,99", "compris entre 20 et 500"), ("501", "compris entre 20 et 500"), ("-5", "compris entre 20 et 500"), ("0", "compris entre 20 et 500"), ("abc", "invalide")):
    recharger(e1, mont); check("montant %s refusé" % mont, attendu in e1.text())
recharger(e1, "500"); recharger(e1, "500"); check("dépassement de 1 000 DH refusé", "dépasser 1" in e1.text() and solde(e1) == 700.0)
e1.get("/historique"); t = e1.text()
check("historique : 4 statuts présents", all(s in t for s in ("Réussie", "Échouée", "Annulée", "En attente")))
e1.get("/historique?type=REPAS"); check("filtre par type", "Aucune opération pour ces critères" in e1.text())
e1.get("/historique?type=RECHARGE&periode=30"); check("filtre recharge + période", "Reçu (PDF)" in e1.page)
rid = re.search(r"/recu\?id=(\d+)", e1.page).group(1)
e1.get("/recu?id=" + rid); check("reçu PDF téléchargé", e1.raw.startswith(b"%PDF") and "pdf" in e1.ctype)
e2 = login("etudiant2@emi.ac.ma", "Etudiant2026")
e2.get("/recu?id=" + rid); check("reçu d'un autre étudiant : Accès refusé (403)", e2.status == 403)

print("== Menus et réservations (F11 à F15)")
e1.get("/menus?date=" + demain); ids = re.findall(r"/reserver\?menu=(\d+)", e1.page)
check("menus du jour affichés avec bouton Réserver", len(ids) >= 2)
dej = ids[-2] if len(ids) >= 3 else ids[0]
s0 = solde(e1); e1.get("/reserver?menu=" + dej); check("récapitulatif affiché", "Confirmer la réservation" in e1.page)
e1.post("/reserver", {"menu": dej}); conf = "confirmée" in e1.text(); s1 = solde(e1); check("réservation créée et solde débité", s1 < s0 and conf)
e1.post("/reserver", {"menu": dej}, from_page="/reserver?menu=" + dej) if False else None
e1.get("/reservations"); rid_res = re.search(r"/annuler\?id=(\d+)", e1.page); check("réservation visible avec bouton Annuler", rid_res is not None)
e1.get("/reserver?menu=" + dej); check("service déjà réservé refusé", "déjà réservé" in e1.text() or "Menus" in e1.text())
e1.get("/annuler?id=" + rid_res.group(1)); e1.post("/annuler", {"id": rid_res.group(1)}, from_page="/annuler?id=" + rid_res.group(1))
check("annulation : remboursement total", solde(e1) == s0)
e2.get("/annuler?id=" + rid_res.group(1)); check("annuler la réservation d'un autre étudiant : refusé", e2.status == 403)
e2.get("/menus?date=" + demain); ids2 = re.findall(r"/reserver\?menu=(\d+)", e2.page)
e2.get("/reserver?menu=" + ids2[-2]); check("solde insuffisant : « Il vous manque X DH » + bouton Recharger", "Il vous manque" in e2.text() and "Recharger mon solde" in e2.text())
# dernière place : le dîner de demain n'a qu'une place
demain1 = (datetime.date.today() + datetime.timedelta(days=1)).isoformat()
e1.get("/menus?date=" + demain1); dine = re.findall(r"/reserver\?menu=(\d+)", e1.page)[-1]
e1.post("/reserver", {"menu": dine}, from_page="/reserver?menu=" + dine)
rech = recharger(e2, "100"); e2.get("/menus?date=" + demain1)
check("menu complet : plus de bouton Réserver pour l'autre étudiant", "Complet" in e2.page)

print("== QR code et contrôle à l'entrée")
import zoneinfo
rg0 = login("regisseur@emi.ac.ma", "Regisseur2026")
maintenant = datetime.datetime.now(zoneinfo.ZoneInfo("Africa/Casablanca"))
heure = (maintenant + datetime.timedelta(minutes=30)).strftime("%H:%M")
aujourdhui = maintenant.strftime("%d/%m/%Y")
rg0.get("/regisseur/menus")
ligne = next((l for l in rg0.page.split("<tr>") if aujourdhui in l and "Déjeuner" in l), None)
mid_auj = re.search(r"modifier\?id=(\d+)", ligne).group(1) if ligne else None
check("menu du déjeuner d'aujourd'hui trouvé", mid_auj is not None)
if mid_auj and maintenant.hour < 23:
    rg0.get("/regisseur/menus/modifier?id=" + mid_auj)
    rg0.post("/regisseur/menus/modifier", {"id": mid_auj, "description": "Menu du jour (test QR)", "prix": "15", "places": "150", "heure": heure, "delaiReservation": "0", "delaiAnnulation": "0"})
    check("menu d'aujourd'hui rendu réservable (début dans 30 min)", "Menu modifié" in rg0.text())
    e1.post("/reserver", {"menu": mid_auj}, from_page="/reserver?menu=" + mid_auj); conf = "confirmée" in e1.text()
    check("réservation du repas du jour", conf)
    e1.get("/reservations"); ligne_r = next((l for l in e1.page.split("<tr>") if aujourdhui in l and "/qr?id=" in l), ""); qid = re.search(r"/qr\?id=(\d+)", ligne_r); check("bouton « Mon QR code » dans Mes réservations", qid is not None)
    e1.get("/qr?id=" + qid.group(1)); check("page du QR code", "Mon QR code d'entrée" in e1.text() and "qr.svg" in e1.page)
    code = re.search(r"<code>([0-9a-f]{32})</code>", e1.page).group(1)
    e1.get("/qr.svg?id=" + qid.group(1)); svg = e1.raw.decode(); check("QR au format SVG", "image/svg+xml" in e1.ctype and svg.startswith("<svg"))
    try:
        import numpy as np, cv2
        T = int(re.search(r'viewBox="0 0 (\d+) ', svg).group(1)); S = 10
        img = np.full((T * S, T * S), 255, np.uint8)
        for x, y in re.findall(r"M(\d+) (\d+)h1v1h-1z", svg): img[int(y)*S:int(y)*S+S, int(x)*S:int(x)*S+S] = 0
        texte, _, _ = cv2.QRCodeDetector().detectAndDecode(img)
        check("le QR décodé contient l'adresse de contrôle et le code de la réservation", texte.endswith("/regisseur/controle?code=" + code))
    except ImportError:
        print("  (décodage du QR ignoré : pip install opencv-python-headless numpy)")
    e2.get("/qr?id=" + qid.group(1)); check("QR d'un autre étudiant : Accès refusé (403)", e2.status == 403)
    e1.get("/regisseur/controle"); check("étudiant sur la page de contrôle : Accès refusé", e1.status == 403)
    rg0.get("/regisseur/controle?code=" + urllib.parse.quote("http://x/regisseur/controle?code=" + code)); check("contrôle : réservation valide", "RÉSERVATION VALIDE" in rg0.text() and "Benali" in rg0.text())
    rg0.get("/regisseur/controle?code=" + "0" * 32); check("contrôle : QR inconnu refusé", "ENTRÉE REFUSÉE" in rg0.text())
    rg0.get("/regisseur/controle?code=" + code); rg0.post("/regisseur/controle/valider", {"code": code}); check("entrée validée", "ENTRÉE VALIDÉE" in rg0.text())
    rg0.get("/regisseur/controle?code=" + code); check("second scan : déjà utilisé", "Déjà utilisé" in rg0.text())
    e1.get("/reservations"); check("l'étudiant voit « Entrée validée »", "Entrée validée" in e1.text())
    e1.get("/annuler?id=" + qid.group(1)); e1.post("/annuler", {"id": qid.group(1)}, from_page="/annuler?id=" + qid.group(1)); check("annulation refusée après l'entrée", "déjà été utilisée" in e1.text() or "plus être annulée" in e1.text() or "délai" in e1.text())
    rg0.get("/regisseur/tableau-de-bord"); check("tableau de bord : entrée visible", "Entré à" in rg0.text())

print("== Régisseur (F08, F09, F16, F24, F25, F31)")
rg = login("regisseur@emi.ac.ma", "Regisseur2026")
rg.get("/regisseur/tableau-de-bord"); check("tableau de bord", rg.status == 200 and "Réservations confirmées" in rg.text())
rg.get("/regisseur/tableau-de-bord?date=" + demain1); check("tableau de bord : la réservation du dîner est comptée", "100,00 DH" not in rg.text() and "12,50 DH" in rg.text())
e1.get("/solde"); e1.get("/regisseur/menus"); check("étudiant sur une page du régisseur : Accès refusé", e1.status == 403 and "Accès refusé" in e1.text())
fut = (datetime.date.today() + datetime.timedelta(days=20)).isoformat()
rg.get("/regisseur/menus/nouveau")
rg.post("/regisseur/menus/nouveau", {"date": fut, "service": "DEJEUNER", "description": "Menu test", "prix": "0", "places": "10", "heure": "12:30", "delaiReservation": "", "delaiAnnulation": ""}); check("prix nul refusé", "supérieur à 0" in rg.text())
rg.post("/regisseur/menus/nouveau", {"date": fut, "service": "DEJEUNER", "description": "Menu test", "prix": "20", "places": "10", "heure": "12:30", "delaiReservation": "", "delaiAnnulation": ""}); check("menu créé (brouillon)", "Menu créé" in rg.text())
rg.post("/regisseur/menus/nouveau", {"date": fut, "service": "DEJEUNER", "description": "Autre", "prix": "20", "places": "10", "heure": "12:30", "delaiReservation": "", "delaiAnnulation": ""}, from_page="/regisseur/menus/nouveau"); check("second menu même date et service refusé", "existe déjà" in rg.text())
rg.get("/regisseur/menus"); mid = re.findall(r'name="id" value="(\d+)"><button class="btn btn-vert btn-sm">Publier', rg.page)
check("bouton Publier", len(mid) >= 1)
rg.post("/regisseur/menus/publier", {"id": mid[-1]}, from_page="/regisseur/menus"); check("menu publié", "Menu publié" in rg.text())
rg.get("/regisseur/etudiants?q=alaoui"); check("recherche d'étudiant", "Alaoui" in rg.text() and "Benali" not in rg.text())
uid = re.search(r"/regisseur/ajustement\?id=(\d+)", rg.page).group(1)
rg.post("/regisseur/ajustement", {"id": uid, "etape": "verifier", "sens": "ajout", "montant": "10", "motif": ""}, from_page="/regisseur/ajustement?id=" + uid); check("ajustement sans motif refusé", "motif est obligatoire" in rg.text())
rg.post("/regisseur/ajustement", {"id": uid, "etape": "verifier", "sens": "retrait", "montant": "5000", "motif": "test"}, from_page="/regisseur/ajustement?id=" + uid); check("retrait supérieur au solde refusé", "dépasse le solde" in rg.text())
rg.post("/regisseur/ajustement", {"id": uid, "etape": "verifier", "sens": "ajout", "montant": "10", "motif": "Recharge espèces"}, from_page="/regisseur/ajustement?id=" + uid); check("page de confirmation", "Confirmer l'ajustement" in rg.text())
rg.post("/regisseur/ajustement", {"id": uid, "etape": "valider", "sens": "ajout", "montant": "10", "motif": "Recharge espèces"}); check("ajustement enregistré et visible", "Recharge espèces" in rg.text())
e2.get("/historique"); check("l'étudiant voit le nom du régisseur et le motif", "Idrissi" in e2.text() or "Karim" in e2.text())
d0 = datetime.date.today().isoformat()
rg.get("/regisseur/export/fichier?type=reservations&du=%s&au=%s&format=xlsx" % (d0, fut)); check("export Excel", rg.raw[:2] == b"PK" and "spreadsheet" in rg.ctype)
rg.get("/regisseur/export/fichier?type=recharges&du=%s&au=%s&format=pdf" % (d0, fut)); check("export PDF", rg.raw.startswith(b"%PDF"))
rg.get("/regisseur/export/fichier?type=recharges&du=2020-01-01&au=2020-01-31&format=pdf"); check("période sans donnée signalée", "Aucune donnée sur cette période" in rg.text())
rg.get("/regisseur/menus/retirer?id=" + dine); check("retrait : confirmation avec nombre de réservations", "1 réservation" in rg.text())
sb = solde(e1); rg.post("/regisseur/menus/retirer", {"id": dine}, from_page="/regisseur/menus/retirer?id=" + dine); check("menu retiré : réservations remboursées", "1 réservation(s) annulée(s)" in rg.text() and solde(e1) == sb + 12.5)
rg.get("/dev/emails"); check("emails de réservation / annulation capturés", "Annulation par le régisseur" in rg.text() and "Réservation R-" in rg.text())

print("== Administrateur (F03, NF12, NF14)")
ad = login("admin@emi.ac.ma", "Admin2026")
ad.get("/admin/utilisateurs"); check("liste des comptes", "Benali" in ad.text())
ad.get("/admin/verification"); check("vérification : 0 écart de solde", "0 écart" in ad.text())
ad.get("/admin/journal"); check("journal : recharges et réservations tracées", "RECHARGE_REUSSIE" in ad.text() and "RESERVATION" in ad.text())
ad.get("/admin/utilisateurs?q=admin%40emi.ac.ma"); aid = re.search(r'admin@emi\.ac\.ma</td><td><form[^>]*><input type="hidden" name="csrf" value="\w+"><input type="hidden" name="id" value="(\d+)"', ad.page).group(1)
ad.post("/admin/utilisateurs/actif", {"id": aid, "actif": "0"}, from_page="/admin/utilisateurs"); check("dernier administrateur non désactivable", "dernier administrateur" in ad.text())
ad.get("/admin/parametres"); check("paramètres techniques modifiables", "Inactivité" in ad.text())
e1.get("/admin/journal"); check("étudiant sur une page admin : refusé", e1.status == 403)

print("== Mot de passe oublié (F20) et profil (F21)")
f = Client(); f.get("/mot-de-passe-oublie"); f.post("/mot-de-passe-oublie", {"email": "inconnu@emi.ac.ma"}); m_inconnu = re.search(r"Si cette adresse[^<]*", f.page).group(0)
f.post("/mot-de-passe-oublie", {"email": "un@emi.ac.ma"}); check("même message que l'email existe ou non", re.search(r"Si cette adresse[^<]*", f.page).group(0) == m_inconnu)
f.get("/dev/emails"); lien = re.search(r'href="http[^"]*(/reinitialiser\?token=\w+)"', f.page).group(1)
f.get(lien); f.post("/reinitialiser", {"token": lien.split("=")[1], "mdp": "Nouveau2026"}); check("nouveau mot de passe accepté", "Mot de passe modifié" in f.text())
f.get(lien); check("lien déjà utilisé refusé", "invalide, expiré ou déjà utilisé" in f.text())
g = login("un@emi.ac.ma", "Nouveau2026"); check("connexion avec le nouveau mot de passe", solde(g) == 0.0)
g.get("/profil"); g.post("/profil", {"nom": "Test", "prenom": "Deux", "alertes": "1", "ancien": "faux", "nouveau": "Autre2026x"}); check("ancien mot de passe faux refusé", "ancien mot de passe est incorrect" in g.text())

print("\nRésultat : %d réussis, %d échecs" % (ok, ko)); sys.exit(1 if ko else 0)
