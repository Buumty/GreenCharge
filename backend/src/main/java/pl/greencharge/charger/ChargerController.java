package pl.greencharge.charger;

import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.greencharge.reservation.OccupiedSlot;
import pl.greencharge.reservation.ReservationService;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/chargers")
public class ChargerController {

    private final ChargerRepository chargerRepository;
    private final ReservationService reservationService;

    public ChargerController(ChargerRepository chargerRepository, ReservationService reservationService) {
        this.chargerRepository = chargerRepository;
        this.reservationService = reservationService;
    }

    @GetMapping
    public List<ChargerResponse> getChargers() {
        return chargerRepository.findAll(Sort.by("id")).stream()
                .map(charger -> new ChargerResponse(charger.getId(), charger.getName()))
                .toList();
    }

    @GetMapping("/{id}/reservations")
    public ResponseEntity<List<OccupiedSlot>> getReservations(@PathVariable Long id,
            @RequestParam Instant rangeStart, @RequestParam Instant rangeEnd) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(reservationService.getChargerAvailability(id, rangeStart, rangeEnd));
    }
}
