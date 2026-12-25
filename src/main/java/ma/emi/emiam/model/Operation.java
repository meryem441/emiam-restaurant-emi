package ma.emi.emiam.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record Operation(long id, long userId, LocalDateTime dateHeure, TypeOp type, String description,
                        BigDecimal montant, BigDecimal soldeAvant, BigDecimal soldeApres, String auteur,
                        Long rechargeId, Long reservationId) {}
