package ma.emi.emiam.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Une ligne de l'historique (F07). soldeApres est null pour une recharge non réussie. */
public record LigneHistorique(LocalDateTime date, String type, String typeCode, String description,
                              BigDecimal montant, BigDecimal soldeApres, String statut, Long rechargeRecuId) {}
