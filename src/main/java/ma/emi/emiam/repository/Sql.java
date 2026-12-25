package ma.emi.emiam.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Petits utilitaires JDBC : toutes les requêtes sont paramétrées (NF11, protection contre l'injection SQL). */
public final class Sql {
    private Sql() {}

    @FunctionalInterface
    public interface RowMapper<T> { T map(ResultSet rs) throws SQLException; }

    private static void lier(PreparedStatement ps, Object[] p) throws SQLException {
        for (int i = 0; i < p.length; i++) ps.setObject(i + 1, p[i]);
    }

    public static <T> List<T> list(Connection c, String sql, RowMapper<T> m, Object... p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            lier(ps, p);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> out = new ArrayList<>();
                while (rs.next()) out.add(m.map(rs));
                return out;
            }
        }
    }

    public static <T> T one(Connection c, String sql, RowMapper<T> m, Object... p) throws SQLException {
        List<T> l = list(c, sql, m, p);
        return l.isEmpty() ? null : l.get(0);
    }

    public static int exec(Connection c, String sql, Object... p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            lier(ps, p);
            return ps.executeUpdate();
        }
    }

    public static long insert(Connection c, String sql, Object... p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            lier(ps, p);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getLong(1) : -1;
            }
        }
    }

    public static java.time.LocalDateTime dt(ResultSet rs, String col) throws SQLException {
        return rs.getObject(col, java.time.LocalDateTime.class);
    }
}
