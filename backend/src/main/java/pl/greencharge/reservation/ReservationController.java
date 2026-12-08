package pl.greencharge.reservation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pl.greencharge.identity.AnonymousUserService;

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
    public List<ReservationResponse> getReservations(HttpServletRequest request, HttpServletResponse response) {
        UUID userId = anonymousUserService.resolveUserId(request, response);
        return reservationService.getMyReservations(userId);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationResponse createReservation(@RequestBody CreateReservationRequest reservation,
            HttpServletRequest request, HttpServletResponse response) {
        UUID userId = anonymousUserService.resolveUserId(request, response);
        return reservationService.createReservation(userId, reservation);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelReservation(@PathVariable Long id, HttpServletRequest request, HttpServletResponse response) {
        UUID userId = anonymousUserService.resolveUserId(request, response);
        reservationService.cancelReservation(userId, id);
    }
}
