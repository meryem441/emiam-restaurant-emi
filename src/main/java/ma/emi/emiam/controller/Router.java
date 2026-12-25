package ma.emi.emiam.controller;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import ma.emi.emiam.Config;
import ma.emi.emiam.model.Role;
import ma.emi.emiam.model.Utilisateur;
import ma.emi.emiam.service.AccesRefuseException;
import ma.emi.emiam.service.BalanceService;
import ma.emi.emiam.service.BusinessException;
import ma.emi.emiam.view.Layout;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/**
 * Routage des pages. Le serveur vérifie les droits à CHAQUE requête, sans se fier à l'interface (NF10) :
 * connexion obligatoire, rôle exigé, jeton CSRF sur tous les formulaires POST.
 */
public final class Router implements HttpHandler {
    public enum Acces { PUBLIC, CONNECTE, ETUDIANT, REGISSEUR, ADMIN }

    @FunctionalInterface
    public interface Handler { void handle(Ctx c) throws Exception; }

    private record Route(Acces acces, Handler h) {}

    private final Map<String, Route> routes = new HashMap<>();

    public void get(String path, Acces a, Handler h) { routes.put("GET " + path, new Route(a, h)); }
    public void post(String path, Acces a, Handler h) { routes.put("POST " + path, new Route(a, h)); }

    private static void parse(String s, Map<String, String> into) {
        if (s == null || s.isEmpty()) return;
        for (String part : s.split("&")) {
            if (part.isEmpty()) continue;
            int i = part.indexOf('=');
            String k = URLDecoder.decode(i < 0 ? part : part.substring(0, i), StandardCharsets.UTF_8);
            String v = i < 0 ? "" : URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8);
            into.put(k, v);
        }
    }

    private static String cookie(HttpExchange ex, String nom) {
        var l = ex.getRequestHeaders().get("Cookie");
        if (l == null) return null;
        for (String h : l) for (String p : h.split(";")) {
            String t = p.trim();
            if (t.startsWith(nom + "=")) return t.substring(nom.length() + 1);
        }
        return null;
    }

    public static void poserCookie(Ctx c, String sessionId) {
        c.nouveauCookie = "EMIAMSESSION=" + sessionId + "; Path=/; HttpOnly; SameSite=Lax" + (Config.getBool("app.https", false) ? "; Secure" : "");
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        Ctx c = new Ctx(ex);
        try {
            if (c.path.startsWith("/static/") && c.method.equals("GET")) { statique(c); return; }
            parse(ex.getRequestURI().getRawQuery(), c.query);
            if (c.method.equals("POST")) {
                try (InputStream in = ex.getRequestBody()) {
                    byte[] b = in.readNBytes(65_536);
                    parse(new String(b, StandardCharsets.UTF_8), c.form);
                }
            }
            boolean[] expiree = {false};
            c.session = SessionStore.trouver(cookie(ex, "EMIAMSESSION"), expiree);
            c.sessionExpiree = expiree[0];
            if (c.session == null) {
                c.session = SessionStore.creer();
                poserCookie(c, c.session.id);
            }
            if (c.session.userId != null) {
                Utilisateur u = BalanceService.utilisateur(c.session.userId);
                if (u == null || !u.actif()) { SessionStore.supprimer(c.session); c.session = SessionStore.creer(); poserCookie(c, c.session.id); }
                else c.user = u;
            }
            Route r = routes.get(c.method + " " + c.path);
            if (r == null) throw new HttpError(404, "Page introuvable");
            if (c.method.equals("POST") && !MessageDigest.isEqual(c.session.csrf.getBytes(StandardCharsets.UTF_8), c.f("csrf").getBytes(StandardCharsets.UTF_8)))
                throw new HttpError(403, "Requête refusée : jeton de sécurité invalide. Rechargez la page et réessayez.");
            verifier(c, r.acces());
            r.h().handle(c);
        } catch (RedirectionConnexion e) {
            c.redirect(c.sessionExpiree ? "/connexion?expiree=1" : "/connexion");
        } catch (HttpError e) {
            c.html(e.status, Layout.erreur(c, e.status, e.getMessage()));
        } catch (AccesRefuseException e) {
            c.html(403, Layout.erreur(c, 403, "Accès refusé"));
        } catch (BusinessException e) {
            c.html(400, Layout.erreur(c, 400, e.getMessage()));
        } catch (Throwable t) {
            t.printStackTrace();
            c.html(500, Layout.erreur(c, 500, "Une erreur interne est survenue. Réessayez plus tard ; si le problème continue, prévenez l'administration."));
        }
    }

    private void verifier(Ctx c, Acces a) {
        if (a == Acces.PUBLIC) return;
        if (c.user == null) throw new RedirectionConnexion();
        boolean ok = switch (a) {
            case ETUDIANT -> c.user.role() == Role.ETUDIANT;
            case REGISSEUR -> c.user.role() == Role.REGISSEUR;
            case ADMIN -> c.user.role() == Role.ADMINISTRATEUR;
            default -> true;
        };
        if (!ok) throw new HttpError(403, "Accès refusé");
    }

    /** Page protégée sans session : retour à la page de connexion. */
    static final class RedirectionConnexion extends HttpError {
        RedirectionConnexion() { super(401, "Connexion requise"); }
    }

    private void statique(Ctx c) {
        String nom = c.path.substring("/static/".length());
        if (nom.contains("..") || nom.contains("/") || nom.contains("\\")) { c.html(404, "Introuvable"); return; }
        try (InputStream in = Router.class.getResourceAsStream("/static/" + nom)) {
            if (in == null) { c.html(404, "Introuvable"); return; }
            String type = nom.endsWith(".css") ? "text/css; charset=utf-8" : nom.endsWith(".js") ? "application/javascript; charset=utf-8"
                : nom.endsWith(".svg") ? "image/svg+xml" : "application/octet-stream";
            c.envoyer(200, type, in.readAllBytes(), null);
        } catch (IOException e) {
            c.html(500, "Erreur");
        }
    }
}
