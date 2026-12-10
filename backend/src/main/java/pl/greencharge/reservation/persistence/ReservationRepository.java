package pl.greencharge.reservation.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM reservations
                WHERE charger_id = :chargerId
                  AND start_at < :requestedEnd
                  AND end_at > :requestedStart
            )
            """, nativeQuery = true)
    boolean existsOverlappingReservation(
            @Param("chargerId") Long chargerId,
            @Param("requestedStart") Instant requestedStart,
            @Param("requestedEnd") Instant requestedEnd);

    List<Reservation> findByUserIdOrderByStartAtAscIdAsc(UUID userId);

    Optional<Reservation> findByIdAndUserId(Long id, UUID userId);

    @Query("""
            select r from Reservation r
            where r.charger.id = :chargerId and r.startAt < :rangeEnd and r.endAt > :rangeStart
            order by r.startAt asc, r.id asc
            """)
    List<Reservation> findOverlappingByChargerId(
            @Param("chargerId") Long chargerId,
            @Param("rangeStart") Instant rangeStart,
            @Param("rangeEnd") Instant rangeEnd);
}
