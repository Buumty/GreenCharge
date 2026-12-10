package pl.greencharge.charger.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pl.greencharge.charger.business.ChargerService;
import pl.greencharge.charger.dto.ChargerResponse;
import pl.greencharge.reservation.business.ReservationService;
import pl.greencharge.reservation.dto.OccupiedSlot;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/chargers")
public class ChargerController {

    private final ChargerService chargerService;
    private final ReservationService reservationService;

    public ChargerController(ChargerService chargerService, ReservationService reservationService) {
        this.chargerService = chargerService;
        this.reservationService = reservationService;
    }

    @GetMapping
    public ResponseEntity<List<ChargerResponse>> getChargers() {
        return ResponseEntity.ok(chargerService.getChargers());
    }

    @GetMapping("/{id}/reservations")
    public ResponseEntity<List<OccupiedSlot>> getOccupiedSlots(@PathVariable Long id,
            @RequestParam Instant rangeStart, @RequestParam Instant rangeEnd) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(reservationService.getChargerAvailability(id, rangeStart, rangeEnd));
    }
}
