package ma.emi.emiam.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** Une réservation avec les informations de son menu et de l'étudiant (pour les listes, le tableau de bord et les exports). */
public record ResaLigne(long id, long menuId, long userId, LocalDate date, Service service, LocalTime heure,
                        Integer delaiAnnulationH, String nom, String prenom, String identifiant,
                        BigDecimal prix, String statut, String codeQr, LocalDateTime entreeLe) {
    public String numero() { return String.format("R-%06d", id); }
    public boolean confirmee() { return "CONFIRMEE".equals(statut); }
    public boolean entreeValidee() { return entreeLe != null; }
    public LocalDateTime debut() { return date.atTime(heure); }
}
