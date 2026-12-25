package ma.emi.emiam.service;

import ma.emi.emiam.model.Menu;
import ma.emi.emiam.model.ResaLigne;
import ma.emi.emiam.model.Service;
import ma.emi.emiam.repository.Database;
import ma.emi.emiam.repository.MenuRepository;
import ma.emi.emiam.repository.ReservationRepository;
import ma.emi.emiam.repository.TransactionRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** F16 : tableau de bord du régisseur pour une date (réservations annulées non comptées). */
public final class StatsService {
    private StatsService() {}

    public record LigneService(Service service, Menu menu, int confirmees, int placesRestantes, BigDecimal total, List<ResaLigne> reservations) {}

    public record Tableau(LocalDate date, List<LigneService> services, TransactionRepository.Bilan recharges) {}

    public static Tableau tableauDeBord(LocalDate jour, String q) {
        return Database.get().tx(c -> {
            List<Menu> menus = MenuRepository.entre(c, jour, jour, false);
            List<ResaLigne> toutes = ReservationRepository.confirmeesDuJour(c, jour, "");
            List<ResaLigne> filtrees = ReservationRepository.confirmeesDuJour(c, jour, q);
            List<LigneService> out = new ArrayList<>();
            for (Service s : Service.values()) {
                Menu m = menus.stream().filter(x -> x.service() == s).findFirst().orElse(null);
                List<ResaLigne> duService = toutes.stream().filter(r -> r.service() == s).toList();
                BigDecimal total = duService.stream().map(ResaLigne::prix).reduce(BigDecimal.ZERO, BigDecimal::add);
                int restantes = m == null ? 0 : Math.max(0, m.places() - duService.size());
                out.add(new LigneService(s, m, duService.size(), restantes, total, filtrees.stream().filter(r -> r.service() == s).toList()));
            }
            TransactionRepository.Bilan bilan = TransactionRepository.rechargesReussies(c, jour.atStartOfDay(), jour.plusDays(1).atStartOfDay());
            return new Tableau(jour, out, bilan);
        });
    }
}
