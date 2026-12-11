# GreenCharge

GreenCharge is an EV charging planner built for the Codibly IT Academy recruitment assignment. It helps drivers choose a charging time based on the forecast UK electricity mix, check charger availability, and manage reservations.

[Live demo](https://green-charge-beryl.vercel.app/) · [Backend on Render](https://greencharge-hdcy.onrender.com) · [Charger API example](https://greencharge-hdcy.onrender.com/api/chargers)

## Features

- View the UK electricity generation mix for today and the next two London calendar days, with the forecast coverage shown for each day.
- Find the contiguous one- to six-hour window with the highest average clean-energy share across the next two London calendar days.
- Check a charger's day-by-day availability and use a recommended time to prefill a reservation.
- Create, view, and cancel your own reservations without an account. The frontend refreshes availability after a successful change or a booking conflict and checks the current state when a write has an uncertain outcome.

## Stack and architecture

| Area | Technologies |
|---|---|
| Frontend | React 19, TypeScript, Vite, CSS, Fetch API |
| Backend | Java 21, Spring Boot 4.1.2, Spring MVC, Spring Data JPA, Maven Wrapper |
| Data | PostgreSQL on Neon, Flyway migrations, UK Carbon Intensity API |
| Testing | JUnit, Spring Boot Test, PostgreSQL Testcontainers, Vitest, React Testing Library, jsdom |
| Deployment | Vercel for the frontend, Docker Web Service on Render for the backend |

```text
backend/
  src/main/java/pl/greencharge/    charger, energy, identity, reservation
  src/main/resources/            Spring configuration and Flyway migrations
  src/test/                      Unit, HTTP and PostgreSQL integration tests
  Dockerfile                     Multi-stage Java 21 container
frontend/
  src/api/                       Shared HTTP client and API errors
  src/features/                  Energy, charger and reservation features
  src/components/, styles/, utils/  Shared UI, styles and time helpers
  test/                          Unit and React interaction tests
  vercel.json                    Same-origin API rewrites
```

Both apps are organized by feature. Backend controllers handle HTTP, services own the business rules, and repositories handle persistence. The frontend uses the same relative `/api` paths locally and in production. Vite proxies them to the local backend, while Vercel rewrites them to Render so the browser can use its same-origin cookie flow.

## Local setup

Use **JDK 21**, **Node.js 24 LTS** (verified with 24.23.0), and a PostgreSQL database you can migrate. Docker is needed to run the backend integration tests.

1. Set the three `SPRING_DATASOURCE_*` variables in your shell or in the Git-ignored `.env.local` at the repository root. Spring reads the file as Java Properties, with one unquoted `KEY=value` per line. Process environment variables take precedence. For Neon, use a PostgreSQL JDBC URL with the required TLS parameters and supply the username and password separately.

   Example `.env.local` with fictional values:

   ```properties
   SPRING_DATASOURCE_URL=jdbc:postgresql://db.example.invalid:5432/greencharge?sslmode=require
   SPRING_DATASOURCE_USERNAME=example_user
   SPRING_DATASOURCE_PASSWORD=example_password
   ```

2. Start the backend from the repository root:

   ```sh
   cd backend
   ./mvnw spring-boot:run
   ```

   On Windows PowerShell, use `.\mvnw.cmd spring-boot:run`. Flyway runs on startup. Keep the backend on port **8080** for the existing Vite proxy.

3. In a separate terminal, from the repository root:

   ```sh
   cd frontend
   npm ci
   npm run dev
   ```

   Open the URL printed by Vite, typically `http://localhost:5173`.

| Variable | Purpose |
|---|---|
| `SPRING_DATASOURCE_URL` | PostgreSQL JDBC URL for the application. A pooled Neon endpoint is supported. |
| `SPRING_DATASOURCE_USERNAME` | Application database user. |
| `SPRING_DATASOURCE_PASSWORD` | Application database password. |
| `SPRING_FLYWAY_URL` | Optional separate JDBC URL for migrations. On Neon, use the direct endpoint for the same database and schema. |
| `SPRING_FLYWAY_USER` | Optional database user with migration privileges. |
| `SPRING_FLYWAY_PASSWORD` | Optional password for the migration user. |
| `GREENCHARGE_COOKIE_SECURE` | Enable the cookie's `Secure` attribute for HTTPS. The default is `false` for local HTTP. |
| `PORT` | Backend HTTP port. Defaults to `8080` and is supplied by Render. |

## API endpoints

| Method and path | Inputs and successful response |
|---|---|
| `GET /api/energy-mix` | `200 OK` with three daily forecasts, fuel shares, clean-energy share, and available and expected interval counts. |
| `GET /api/charging-window` | `hours` is an integer from 1 to 6. Returns `200 OK` with the recommended start, end and average clean-energy share. |
| `GET /api/chargers` | `200 OK` with charger IDs and names. |
| `GET /api/chargers/{id}/reservations` | `rangeStart` and `rangeEnd` are ISO 8601 instants. Returns `200 OK` with overlapping occupied intervals. |
| `GET /api/reservations` | `200 OK` with the current browser identity's reservations. Sets the identity cookie if needed. |
| `POST /api/reservations` | JSON body with `chargerId`, `startAt` (an ISO 8601 instant), and integer `durationHours` from 1 to 6. Returns `201 Created` with the saved reservation. |
| `DELETE /api/reservations/{id}` | Cancels a reservation owned by the current identity. Returns `204 No Content`. |

API clients should call `GET /api/reservations` first and retain its cookie. Both POST and DELETE require the header `X-GreenCharge-Request: true`. Application errors use Spring's Problem Details format. Key responses include `400` for invalid input, `403` for missing or invalid write protection, `404` for a missing or inaccessible resource or unavailable charging window, `409` for an overlapping reservation, and `502` when the upstream energy request fails.

## Key decisions

### Charging window algorithm

The backend fetches half-hour generation intervals for tomorrow and the following day in `Europe/London`. It validates each interval, keeps the first valid record for each start instant, and sorts intervals by start time in a `TreeMap`. The app's clean-energy share is the sum of wind, solar, hydro, biomass and nuclear shares in each interval.

For a request of `h` hours, a deque holds at most `k = 2h` consecutive intervals. A running sum adds each new interval and subtracts the one leaving the window. A gap resets the window. Since all full windows contain the same number of intervals, comparing sums is sufficient to choose the highest average. Equal scores keep the earliest window. If none fits, the endpoint returns `404`.

For `n` input intervals and `s` fuel-share entries, total processing time is `O(s + n log n)` in the worst case. Ordering and deduplication account for the logarithmic factor. The sliding window makes a single ordered pass with `O(k)` window storage, and the map holds up to `O(n)` intervals.

### Reservation concurrency

Availability in the browser is advisory. Each create request uses a PostgreSQL transaction at **READ COMMITTED** and takes a pessimistic write lock on the selected charger row. After acquiring the lock, the service reads the current time, checks for overlap with a SQL `EXISTS` query, and inserts the reservation before releasing the lock at transaction end. Requests for the same charger take turns, and the overlap query can see reservations committed by the previous lock holder. Different chargers use different rows.

Intervals are half-open, `[start, end)`, so one reservation may start exactly when another ends. Database constraints enforce valid duration and charger references. Overlap protection depends on writers using the same locking protocol.

### Anonymous browser identity

The server issues a random UUID in a `greencharge_user` cookie with `HttpOnly`, `SameSite=Lax`, and the `/api` path. Set `GREENCHARGE_COOKIE_SECURE=true` for HTTPS. The browser shares one in-flight identity request within the running app before allowing writes. Listing and cancellation are scoped to the UUID in the cookie. The custom write header adds protection against cross-origin form submissions. Cookie-based anonymous identity provides browser recognition only. Full account authentication is outside the scope of GreenCharge.

### Time zones and incomplete forecasts

Reservations and recommendation boundaries use absolute instants. The UI displays them in `Europe/London`, including the UTC offset to distinguish repeated times when clocks go back. London calendar days can have 46, 48, or 50 half-hour intervals. Durations use elapsed time and can span midnight or a daylight saving transition.

The daily forecast reports both available and expected interval counts. A partial day's averages use the valid intervals received. A day without valid intervals has a null clean-energy share and an empty mix. A missing interval breaks continuity for recommendations even if there is enough data to show a partial daily average.

## Testing

**238 backend tests** cover business rules, HTTP contracts, Flyway migrations, constraints and concurrent reservations. PostgreSQL integration tests use a disposable PostgreSQL 18.7 Testcontainer with an isolated configuration and a fixed clock. Energy integration tests use controlled responses. The suite does not require Neon or the live Carbon Intensity API.

**45 frontend tests** cover time and overlap logic, API response validation, anonymous identity, cold start recovery, and user flows such as taking a recommendation, booking a slot, recovering from an uncertain write, and cancelling. The tests use a fixed clock where needed and stub `fetch`. They run without the deployed services.

The suites prioritize booking conflicts, reservation ownership, and time boundaries because errors there can let a user book the wrong slot or affect another user's reservation.

| Suite | Commands |
|---|---|
| Backend, from `backend/` with Docker running | `./mvnw verify` or `.\mvnw.cmd verify` on Windows |
| Frontend, from `frontend/` after `npm ci` | `npm test`, `npm run lint`, `npm run build` |

## Deployment

- **Vercel** builds the Vite app from `frontend/`. The rewrite in `frontend/vercel.json` forwards `/api/*` to Render and preserves the `/api` prefix. [Vercel rewrite documentation](https://vercel.com/docs/routing/rewrites)
- **Render** runs the backend as a Docker Web Service on the Free plan. Set the root directory to `backend`, the Dockerfile path to `./Dockerfile`, and the build context to `.`. Leave Docker Command blank and use `/api/chargers` for the HTTP health check. The image builds with Maven Wrapper, skips tests during image assembly, and runs the JAR as a non-root user on `0.0.0.0:$PORT`. The JVM heap is capped at 50% of container memory to leave room for non-heap usage on a 512 MB instance.
- **Neon** stores chargers and reservations. Set database credentials in Render's environment settings. Flyway applies migrations at startup and can use a direct connection independently of the application's pooled connection.

## Known limitations

- The [Render Free service](https://render.com/docs/free#spinning-down-on-idle) goes idle after 15 minutes without inbound traffic. While it wakes up, the frontend shows a connection message and checks the same-origin `GET /api/chargers` before opening the dashboard. It makes up to 10 attempts in about 100 seconds, including time spent waiting for responses. The dashboard opens automatically when a valid charger list arrives. If the limit is reached, **Try again** starts a fresh cycle.
- Recommendations depend on forecast coverage and optimize forecast clean-energy share. Charger availability is checked separately, and the app does not control physical charging.
- Reservation ownership follows the browser cookie. Clearing or losing it, changing browsers, or switching devices can leave existing reservations inaccessible. There is no account recovery or cross-device synchronization.
- A network failure during a write can leave the outcome uncertain. The app refreshes the relevant data and avoids automatically replaying writes.
