package ma.emi.emiam.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Recharge(long id, long userId, BigDecimal montant, StatutRecharge statut, LocalDateTime creeLe,
                       String detail) {
    public String numeroRecu() { return String.format("REC-%06d", id); }
}
