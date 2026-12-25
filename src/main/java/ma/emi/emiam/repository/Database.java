package ma.emi.emiam.repository;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;

/** Accès à la base de données relationnelle (H2, MySQL/MariaDB ou PostgreSQL) avec un petit pool de connexions. */
public final class Database {
    public enum Dialect { H2, MYSQL, POSTGRES }

    @FunctionalInterface
    public interface Work<T> { T run(Connection c) throws SQLException; }

    private static Database instance;

    private final String url, user, password;
    public final Dialect dialect;
    private final ArrayBlockingQueue<Connection> idle = new ArrayBlockingQueue<>(64);
    private final Semaphore permits;

    private Database(String url, String user, String password, int max) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.permits = new Semaphore(max);
        String u = url.toLowerCase();
        if (u.startsWith("jdbc:mysql") || u.startsWith("jdbc:mariadb")) dialect = Dialect.MYSQL;
        else if (u.startsWith("jdbc:postgresql")) dialect = Dialect.POSTGRES;
        else dialect = Dialect.H2;
    }

    public static synchronized Database init(String url, String user, String password) {
        instance = new Database(url, user, password, 24);
        return instance;
    }

    public static Database get() {
        if (instance == null) throw new IllegalStateException("Base de données non initialisée");
        return instance;
    }

    public String url() { return url; }

    private Connection emprunter() throws SQLException {
        try {
            permits.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrompu", e);
        }
        try {
            Connection c = idle.poll();
            if (c != null && !c.isValid(2)) {
                try { c.close(); } catch (SQLException ignored) { }
                c = null;
            }
            if (c == null) {
                c = DriverManager.getConnection(url, user, password);
                c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            }
            return c;
        } catch (SQLException e) {
            permits.release();
            throw e;
        }
    }

    private void rendre(Connection c) {
        try {
            c.setAutoCommit(true);
            if (!idle.offer(c)) c.close();
        } catch (SQLException e) {
            try { c.close(); } catch (SQLException ignored) { }
        } finally {
            permits.release();
        }
    }

    /** Exécute le travail dans UNE transaction : tout réussit ensemble ou rien n'est enregistré (RG4). */
    public <T> T tx(Work<T> work) {
        Connection c = null;
        try {
            c = emprunter();
            c.setAutoCommit(false);
            T r = work.run(c);
            c.commit();
            return r;
        } catch (SQLException e) {
            annuler(c);
            throw new DataException(e);
        } catch (RuntimeException e) {
            annuler(c);
            throw e;
        } finally {
            if (c != null) rendre(c);
        }
    }

    private static void annuler(Connection c) {
        if (c == null) return;
        try { c.rollback(); } catch (SQLException ignored) { }
    }
}
