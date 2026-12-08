package pl.greencharge.reservation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    boolean existsByCharger_IdAndStartAtLessThanAndEndAtGreaterThan(
            Long chargerId, Instant requestedEnd, Instant requestedStart);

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
