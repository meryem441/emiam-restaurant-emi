package ma.emi.emiam.controller;

import com.sun.net.httpserver.HttpExchange;
import ma.emi.emiam.model.Utilisateur;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Contexte d'une requête : paramètres, session, utilisateur connecté, réponses. */
public final class Ctx {
    public final HttpExchange ex;
    public final String method, path;
    public final Map<String, String> query = new HashMap<>();
    public final Map<String, String> form = new HashMap<>();
    public Session session;
    public Utilisateur user;
    public boolean sessionExpiree;
    String nouveauCookie;

    Ctx(HttpExchange ex) {
        this.ex = ex;
        this.method = ex.getRequestMethod();
        this.path = ex.getRequestURI().getPath();
    }

    public String q(String k) { return query.getOrDefault(k, ""); }
    public String f(String k) { return form.getOrDefault(k, "").trim(); }
    /** Valeur brute (mots de passe : les espaces comptent). */
    public String raw(String k) { return form.getOrDefault(k, ""); }

    public long qLong(String k, long def) {
        try { return Long.parseLong(q(k).trim()); } catch (NumberFormatException e) { return def; }
    }

    public long fLong(String k, long def) {
        try { return Long.parseLong(f(k)); } catch (NumberFormatException e) { return def; }
    }

    public void flash(String type, String msg) {
        session.flashType = type;
        session.flashMsg = msg;
    }

    public void html(int status, String body) { envoyer(status, "text/html; charset=utf-8", body.getBytes(StandardCharsets.UTF_8), null); }

    public void redirect(String to) {
        ex.getResponseHeaders().add("Location", to);
        envoyer(303, "text/plain", new byte[0], null);
    }

    public void fichier(String type, String nom, byte[] data) {
        envoyer(200, type, data, "attachment; filename=\"" + nom.replace("\"", "") + "\"");
    }

    void envoyer(int status, String type, byte[] data, String disposition) {
        try {
            var h = ex.getResponseHeaders();
            h.set("Content-Type", type);
            if (disposition != null) h.set("Content-Disposition", disposition);
            if (nouveauCookie != null) h.add("Set-Cookie", nouveauCookie);
            h.set("X-Content-Type-Options", "nosniff");
            h.set("X-Frame-Options", "DENY");
            h.set("Referrer-Policy", "same-origin");
            h.set("Content-Security-Policy", "default-src 'self'; style-src 'self'; script-src 'self'; img-src 'self' data:; form-action 'self'");
            if (!type.startsWith("text/css") && !type.startsWith("application/javascript")) h.set("Cache-Control", "no-store");
            ex.sendResponseHeaders(status, data.length == 0 ? -1 : data.length);
            if (data.length > 0) try (OutputStream os = ex.getResponseBody()) { os.write(data); }
            else ex.close();
        } catch (IOException e) {
            // client parti : rien à faire
        }
    }
}
