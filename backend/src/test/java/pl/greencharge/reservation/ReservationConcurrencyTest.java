package pl.greencharge.reservation;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pl.greencharge.charger.persistence.ChargerRepository;
import pl.greencharge.reservation.business.ReservationService;
import pl.greencharge.reservation.business.exception.ReservationConflictException;
import pl.greencharge.reservation.dto.CreateReservationRequest;
import pl.greencharge.reservation.dto.ReservationResponse;
import pl.greencharge.reservation.persistence.Reservation;
import pl.greencharge.reservation.persistence.ReservationRepository;
import pl.greencharge.support.PostgresIntegrationTest;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class ReservationConcurrencyTest extends PostgresIntegrationTest {

    private static final UUID FIRST = UUID.fromString("123e4567-e89b-42d3-a456-426614174000");
    private static final UUID SECOND = UUID.fromString("123e4567-e89b-42d3-a456-426614174001");
    private static final Instant START = Instant.parse("2026-03-29T00:30:45.123456Z");
    private static final Instant END = START.plus(Duration.ofHours(2));
    private static final long RESULT_TIMEOUT = 10;

    @Autowired
    private ReservationService service;

    @Autowired
    private ChargerRepository chargers;

    @Autowired
    private ReservationRepository reservations;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void simultaneousRequestsForSameChargerHaveExactlyOneWinner() throws Exception {
        List<Optional<ReservationResponse>> results = createConcurrently(CHARGER_ONE, CHARGER_ONE);

        assertThat(results.stream().filter(Optional::isPresent)).hasSize(1);
        boolean firstWon = results.getFirst().isPresent();
        ReservationResponse winner = (firstWon ? results.getFirst() : results.getLast()).orElseThrow();
        assertThat(storedRows()).containsExactly(
                new StoredRow(winner.id(), CHARGER_ONE, firstWon ? FIRST : SECOND, START, END));
    }

    @Test
    void simultaneousRequestsForDifferentChargersBothCommit() throws Exception {
        List<Optional<ReservationResponse>> results = createConcurrently(CHARGER_ONE, CHARGER_TWO);
        ReservationResponse first = results.getFirst().orElseThrow();
        ReservationResponse second = results.getLast().orElseThrow();

        assertThat(storedRows()).containsExactlyInAnyOrder(
                new StoredRow(first.id(), CHARGER_ONE, FIRST, START, END),
                new StoredRow(second.id(), CHARGER_TWO, SECOND, START, END));
    }

    @Test
    void blockedSessionSeesConflictAfterBlockingTransactionCommits() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        var locked = new CompletableFuture<Integer>();
        var release = new CountDownLatch(1);
        try {
            Future<?> holder = holdFirstCharger(workers, locked, release, true);
            int blockerPid = locked.get(RESULT_TIMEOUT, SECONDS);
            assertThat(storedRows()).isEmpty();
            Future<ReservationResponse> waiter = workers.submit(() -> create(SECOND, CHARGER_ONE));

            await().atMost(Duration.ofSeconds(6)).untilAsserted(() -> {
                List<Integer> blockedPids = jdbc.queryForList("""
                        select pid from pg_stat_activity
                        where datname = current_database()
                          and pid <> pg_backend_pid()
                          and wait_event_type = 'Lock'
                          and lower(query) like '%chargers%'
                          and ? = any(pg_blocking_pids(pid))
                        """, Integer.class, blockerPid);
                assertThat(blockedPids).hasSize(1);
            });

            release.countDown();
            holder.get(RESULT_TIMEOUT, SECONDS);
            assertThatThrownBy(() -> waiter.get(RESULT_TIMEOUT, SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ReservationConflictException.class);
            assertThat(storedRows()).singleElement().satisfies(row -> {
                assertThat(row.id()).isPositive();
                assertThat(row).isEqualTo(new StoredRow(row.id(), CHARGER_ONE, FIRST, START, END));
            });
        } finally {
            release.countDown();
            stop(workers);
        }
    }

    @Test
    void differentChargerCanCommitWhileFirstChargerRemainsLocked() throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        var locked = new CompletableFuture<Integer>();
        var release = new CountDownLatch(1);
        try {
            Future<?> holder = holdFirstCharger(workers, locked, release, false);
            locked.get(RESULT_TIMEOUT, SECONDS);
            Future<ReservationResponse> independent = workers.submit(() -> create(SECOND, CHARGER_TWO));

            ReservationResponse result = independent.get(RESULT_TIMEOUT, SECONDS);
            assertThat(holder.isDone()).isFalse();
            assertThat(storedRows()).containsExactly(new StoredRow(result.id(), CHARGER_TWO, SECOND, START, END));

            release.countDown();
            holder.get(RESULT_TIMEOUT, SECONDS);
        } finally {
            release.countDown();
            stop(workers);
        }
    }

    private List<Optional<ReservationResponse>> createConcurrently(long firstCharger, long secondCharger)
            throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            Future<ReservationResponse> first = workers.submit(() -> {
                ready.countDown();
                awaitLatch(start);
                return create(FIRST, firstCharger);
            });
            Future<ReservationResponse> second = workers.submit(() -> {
                ready.countDown();
                awaitLatch(start);
                return create(SECOND, secondCharger);
            });
            awaitLatch(ready);
            start.countDown();
            return List.of(resultOrConflict(first), resultOrConflict(second));
        } finally {
            start.countDown();
            stop(workers);
        }
    }

    private Future<?> holdFirstCharger(ExecutorService workers, CompletableFuture<Integer> locked,
                                       CountDownLatch release, boolean insert) {
        return workers.submit(() -> {
            var transaction = new TransactionTemplate(transactionManager);
            transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            try {
                transaction.executeWithoutResult(status -> {
                    var charger = chargers.findByIdForUpdate(CHARGER_ONE).orElseThrow();
                    if (insert) {
                        reservations.saveAndFlush(new Reservation(charger, FIRST, START, END, NOW));
                    }
                    locked.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    awaitLatch(release);
                });
            } catch (RuntimeException | Error failure) {
                locked.completeExceptionally(failure);
                throw failure;
            }
        });
    }

    private ReservationResponse create(UUID owner, long chargerId) {
        return service.createReservation(owner, new CreateReservationRequest(chargerId, START, 2));
    }

    private List<StoredRow> storedRows() {
        return jdbc.query("select id, charger_id, user_id, start_at, end_at from reservations", (rs, row) ->
                new StoredRow(rs.getLong("id"), rs.getLong("charger_id"), rs.getObject("user_id", UUID.class),
                        rs.getObject("start_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("end_at", OffsetDateTime.class).toInstant()));
    }

    private static Optional<ReservationResponse> resultOrConflict(Future<ReservationResponse> result) throws Exception {
        try {
            return Optional.of(result.get(RESULT_TIMEOUT, SECONDS));
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof ReservationConflictException) {
                return Optional.empty();
            }
            throw exception;
        }
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(25, SECONDS)).as("worker synchronization").isTrue();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Worker interrupted while waiting for synchronization", exception);
        }
    }

    private static void stop(ExecutorService workers) throws InterruptedException {
        workers.shutdown();
        try {
            if (!workers.awaitTermination(16, SECONDS)) {
                workers.shutdownNow();
                assertThat(workers.awaitTermination(16, SECONDS)).as("executor termination").isTrue();
            }
        } finally {
            workers.shutdownNow();
        }
    }

    private record StoredRow(long id, long chargerId, UUID owner, Instant startAt, Instant endAt) {
    }
}
