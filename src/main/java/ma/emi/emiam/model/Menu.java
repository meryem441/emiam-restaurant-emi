package ma.emi.emiam.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public record Menu(long id, LocalDate date, Service service, String description, BigDecimal prix, int places,
                   LocalTime heureDebut, Integer delaiReservationH, Integer delaiAnnulationH, boolean publie,
                   int reservees) {
    public LocalDateTime debut() { return date.atTime(heureDebut); }
    public int restantes() { return Math.max(0, places - reservees); }
}
