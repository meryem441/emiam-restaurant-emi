package ma.emi.emiam;

import com.sun.net.httpserver.HttpServer;
import ma.emi.emiam.controller.AdminController;
import ma.emi.emiam.controller.AuthController;
import ma.emi.emiam.controller.EtudiantController;
import ma.emi.emiam.controller.RegisseurController;
import ma.emi.emiam.controller.Router;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.Schema;
import ma.emi.emiam.service.Maintenance;
import ma.emi.emiam.service.Params;
import ma.emi.emiam.service.Seed;

import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

/** Point d'entrée : connexion à la base, création du schéma, données de démonstration, démarrage du serveur web. */
public final class Main {
    private Main() {}

    public static Database demarrerBase() {
        String url = Config.get("db.url", "jdbc:h2:file:./data/emiam;LOCK_TIMEOUT=10000");
        Database db = Database.init(url, Config.get("db.user", "sa"), Config.get("db.password", ""));
        Schema.creer(db);
        Params.charger(db);
        if (Config.getBool("app.seed", true)) Seed.creerSiVide();
        return db;
    }

    public static HttpServer creerServeur(int port) throws Exception {
        Router router = new Router();
        AuthController.register(router);
        EtudiantController.register(router);
        RegisseurController.register(router);
        AdminController.register(router);
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 128);
        server.createContext("/", router);
        server.setExecutor(Executors.newFixedThreadPool(64));
        return server;
    }

    public static void main(String[] args) throws Exception {
        System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, java.nio.charset.StandardCharsets.UTF_8));
        System.setErr(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true, java.nio.charset.StandardCharsets.UTF_8));
        Database db = demarrerBase();
        int port = Config.getInt("http.port", 8080);
        HttpServer server = creerServeur(port);
        Maintenance.demarrer();
        server.start();
        System.out.println("=====================================================");
        System.out.println(" Emiam démarré : http://localhost:" + port);
        System.out.println(" Base de données : " + db.dialect + " (" + db.url().replaceAll("password=[^;&]*", "password=***") + ")");
        System.out.println(" Emails capturés : http://localhost:" + port + "/dev/emails");
        System.out.println(" Comptes de démonstration : voir README.md (etudiant1@emi.ac.ma / Etudiant2026 ...)");
        System.out.println(" Arrêt : Ctrl+C");
        System.out.println("=====================================================");
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { Maintenance.arreter(); server.stop(0); }));
    }
}
