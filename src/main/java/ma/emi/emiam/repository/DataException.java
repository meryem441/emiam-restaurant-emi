package ma.emi.emiam.repository;

import java.sql.SQLException;

public class DataException extends RuntimeException {
    public DataException(SQLException cause) { super(cause.getMessage(), cause); }

    /** Violation d'unicité (identifiant, email, jeton de recharge, menu déjà existant...). */
    public boolean doublon() {
        if (getCause() instanceof SQLException e) {
            String s = e.getSQLState();
            if ("23505".equals(s)) return true;
            if ("23000".equals(s) && e.getErrorCode() == 1062) return true;
            String m = String.valueOf(e.getMessage()).toLowerCase();
            return m.contains("duplicate") || m.contains("unique index");
        }
        return false;
    }
}
