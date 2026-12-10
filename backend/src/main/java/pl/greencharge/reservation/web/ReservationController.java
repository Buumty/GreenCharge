package pl.greencharge.reservation.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.greencharge.identity.AnonymousUserService;
import pl.greencharge.reservation.business.ReservationService;
import pl.greencharge.reservation.dto.CreateReservationRequest;
import pl.greencharge.reservation.dto.ReservationResponse;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationService reservationService;
    private final AnonymousUserService anonymousUserService;

    public ReservationController(ReservationService reservationService, AnonymousUserService anonymousUserService) {
        this.reservationService = reservationService;
        this.anonymousUserService = anonymousUserService;
    }

    @GetMapping
    public ResponseEntity<List<ReservationResponse>> getReservations(
            HttpServletRequest request, HttpServletResponse response) {
        UUID userId = anonymousUserService.resolveUserId(request, response);
        return ResponseEntity.ok(reservationService.getMyReservations(userId));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ReservationResponse> createReservation(
            @RequestBody CreateReservationRequest reservation,
            HttpServletRequest request, HttpServletResponse response) {
        UUID userId = anonymousUserService.resolveUserId(request, response);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reservationService.createReservation(userId, reservation));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancelReservation(
            @PathVariable Long id, HttpServletRequest request, HttpServletResponse response) {
        UUID userId = anonymousUserService.resolveUserId(request, response);
        reservationService.cancelReservation(userId, id);
        return ResponseEntity.noContent().build();
    }
}
