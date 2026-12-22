# Holiday API: Specification

Status: approved.

## Goal

Three read-only endpoints over the [Nager.Date](https://date.nager.at/Api) public holiday data:

1. **Last celebrated holidays**: the last 3 holidays celebrated in a country (date and name).
2. **Weekday holiday counts**: for a year and several countries, the number of public holidays not falling on a weekend, per country, sorted descending.
3. **Shared holidays**: for a year and two countries, the deduplicated dates celebrated in both, with local names.

## Out of scope

- Authentication, rate limiting, persistence, pagination.
- Country-specific weekends (see I4).
- Holidays of a single subdivision (state, canton, county).
- Retries and circuit breakers. Timeouts and caching are this phase's resilience measures.

## Data source

`GET https://date.nager.at/api/v3/PublicHolidays/{year}/{countryCode}`, no authentication.
Fields used: `date`, `name` (English), `localName`, `global`, `types`. Other fields are ignored.

v4 is not used: its holidays have no `localName`, which feature 3 needs.

Observed behaviour the design and tests rely on:

| Case | Nager response |
|---|---|
| Unknown country code (`XX`) | 404, problem details |
| Lowercase code (`nl`) | 200, same data as `NL` |
| Year outside current year ± 50 | 400, problem details |
| Regional holiday | `global: false`; 10 of 19 DE entries in 2026 |
| Several entries on one date | Occurs; ES, CH and US in 2026 |
| Non-public holiday | `types` without `Public`; NL Good Friday is `School`, `Authorities`, `Observance` |

## Interpretations

| # | Rule | Reason |
|---|---|---|
| I1 | Only nationwide holidays (`global: true`) are used, in all features. | A holiday in one state is not a holiday of the country. Without this, DE, CH and ES results are dominated by regional entries. |
| I2 | Feature 2 counts only holidays whose `types` include `Public`. Features 1 and 3 accept every type. | Feature 2 says "public holidays"; features 1 and 3 say "holidays". |
| I3 | "Celebrated" means before today: a holiday dated today is still in progress and is excluded. Today comes from the injected `Clock`, in the server's time zone. | "Celebrated" is past tense. The `Clock` keeps it deterministic and testable. Per-country time zones are ignored. |
| I4 | The weekend is Saturday and Sunday for every country. | Nager v3 has no weekend data. |
| I5 | Feature 2 counts distinct dates: two holidays on one weekday count once. | Counts days off and tolerates duplicate entries. |
| I6 | Feature 3 lists each date once. A country with several holidays on that date lists all their local names, without repeats. | "Deduplicated list of dates". |
| I7 | Feature 1 returns the English `name`; feature 3 returns `localName`. | Matches the wording of each requirement. |
| I8 | Feature 1 crosses the year boundary: when fewer than 3 of the current year's holidays have passed, the rest come from the previous year. One year back is enough. | On January 5 only New Year's Day has passed; for GB, whose first nationwide holiday of 2026 is 3 April, none has until then. All 204 Nager countries have at least 3 nationwide holidays a year (checked for 2025 and 2026). |

## API

Base path `/api/v1`, JSON only. Country codes are ISO 3166-1 alpha-2, accepted in any case and normalized to upper case. Lists are accepted comma-separated (`countryCodes=NL,DE`) or repeated (`countryCodes=NL&countryCodes=DE`).

A path variable identifies the resource: feature 1 is about one country. Features 2 and 3 compute over several countries and a year, which are peer inputs, so all of them are query parameters.

### Last celebrated holidays

`GET /api/v1/countries/{countryCode}/holidays/last-celebrated`

| Parameter | Rules |
|---|---|
| `countryCode` (path) | 2 letters. |

Returns the 3 most recent holidays before today (I3), newest first. When fewer than 3 of the current year's holidays have passed, the rest come from the previous year (I8), which is fetched only then.

Example, today = 2026-12-21:

```json
[
  { "date": "2026-05-25", "name": "Whit Monday" },
  { "date": "2026-05-24", "name": "Pentecost" },
  { "date": "2026-05-14", "name": "Ascension Day" }
]
```

Example across the year boundary, today = 2027-01-05:

```json
[
  { "date": "2027-01-01", "name": "New Year's Day" },
  { "date": "2026-12-26", "name": "St. Stephen's Day" },
  { "date": "2026-12-25", "name": "Christmas Day" }
]
```

### Weekday holiday counts

`GET /api/v1/holidays/weekday-counts?year=2026&countryCodes=NL,BE,DE`

| Parameter | Rules |
|---|---|
| `year` | Required integer. |
| `countryCodes` | Required, 1–50 codes of 2 letters. Duplicates are ignored. |

One entry per country: public holidays (I2) on Monday–Friday (I4), counted as distinct dates (I5). Sorted by count descending, then country code ascending.

```json
[
  { "countryCode": "BE", "weekdayHolidays": 8 },
  { "countryCode": "DE", "weekdayHolidays": 7 },
  { "countryCode": "NL", "weekdayHolidays": 6 }
]
```

### Shared holidays

`GET /api/v1/holidays/shared?year=2026&countryCodes=NL,BE`

| Parameter | Rules |
|---|---|
| `year` | Required integer. |
| `countryCodes` | Required, exactly 2 distinct codes of 2 letters, compared ignoring case. Duplicates are ignored. |

Dates on which both countries have a holiday, ascending, each once (I6). `localNames` is keyed by country code, in request order.

```json
[
  { "date": "2026-01-01", "localNames": { "NL": ["Nieuwjaarsdag"], "BE": ["Nieuwjaar"] } },
  { "date": "2026-12-25", "localNames": { "NL": ["Eerste Kerstdag"], "BE": ["Kerstdag"] } }
]
```

Excerpt: NL and BE share 8 dates in 2026.

### Errors

Every error is an RFC 9457 `ProblemDetail` (`application/problem+json`) naming the offending parameter or country code.

| Case | Status |
|---|---|
| Missing, malformed or out-of-rule parameter | 400 |
| Year not supported by Nager | 400 |
| Unknown country code (any code in a list fails the request) | 404 |
| Nager error status or unreadable response | 502 |
| Nager timeout | 504 |

## Design

| Type | Package | Responsibility |
|---|---|---|
| `HolidayController` | `controller` | The three endpoints and their validation. Binds country code lists to a `SequencedSet<CountryCode>`: duplicates in any case collapse, request order is kept. |
| `HolidayService` | `service` | All business logic for the three features. |
| `NagerClient` | `client` | Calls Nager, caches responses, translates Nager errors to exceptions. |
| `NagerHoliday` | `client` | Record of the v3 fields used. |
| `CountryCode` | `dto` | Value object for an ISO 3166-1 alpha-2 code. Its constructor rejects anything but 2 letters and upper-cases the rest, so `nl` and `NL` are equal everywhere, cache keys included. Spring binds request parameters to it through that constructor. |
| `CelebratedHoliday`, `WeekdayHolidayCount`, `SharedHoliday` | `dto` | Response records. Country codes in them are plain strings. |
| `UnknownCountryException`, `UnsupportedYearException`, `HolidayProviderException`, `HolidayProviderTimeoutException` | `exception` | Failure types raised by `NagerClient`. |
| `InvalidCountryCodeException` | `exception` | Raised by `CountryCode` for a malformed code. Spring reports it as a type mismatch, which `ApiExceptionHandler` turns into the same 400 detail as a validation error. |
| `ApiExceptionHandler` | `exception` | `@RestControllerAdvice` extending `ResponseEntityExceptionHandler`, so Spring MVC's own errors are `ProblemDetail` too. |
| `NagerProperties` | `config` | `@ConfigurationProperties("nager")` record: base URL, connect and read timeouts. |
| `NagerClientConfig`, `ClockConfig` | `config` | The Nager `RestClient` bean and the `Clock` bean. |

### Caching

- `NagerClient.getPublicHolidays(year, countryCode)` is `@Cacheable("nagerHolidays")`. The key is `(year, countryCode)`.
- Not `sync = true`: Caffeine would then call Nager inside a `ConcurrentHashMap` lock, and on Java 21 a virtual thread blocking inside a lock pins its carrier thread. A request fetching as many cold countries as the server has CPU cores then stalls until the read timeout (`NL,BE,DE` returns 504 on 2 CPUs). Java 24+ (JEP 491) removes the pinning; the project targets Java 21. The cost: concurrent requests that miss the same key at the same moment each call Nager once. One request never fetches a key twice: the codes arrive as a set, and the service starts one fetch per code.
- Caffeine spec: `maximumSize=1000,expireAfterWrite=24h`. Past years never change; 24 hours picks up corrections to the current year. Entries are small lists, so the cache stays in the low megabytes.
- Failures are exceptions, so they are never cached.

### Concurrency

Features 2 and 3 fetch their countries in parallel with `CompletableFuture` on Spring's `applicationTaskExecutor`, which runs on virtual threads with `spring.threads.virtual.enabled=true`. A cold request then costs about one Nager round trip instead of one per country. `HolidayService` receives the executor as a constructor argument, so unit tests run without Spring.

Results are joined in request order. The first failed fetch in that order fails the request with its original exception, unwrapped from `CompletionException`, so the service throws what a direct call would. Fetches still in flight complete in the background and fill the cache.

### Complexity

With n holidays per country-year (at most about 35) and k countries:

- Feature 1: filter, sort newest first, take 3: O(n log n). At most one extra fetch, for the previous year (I8).
- Feature 2: one pass per country into a `Set<LocalDate>`: O(n) per country. Sorting the result is O(k log k).
- Feature 3: index each country's local names by date in a `Map` (one pass each), keep the dates in both, sort them: O(n + s log s) for s shared dates.

### Configuration

```properties
spring.threads.virtual.enabled=true
spring.cache.cache-names=nagerHolidays
spring.cache.caffeine.spec=maximumSize=1000,expireAfterWrite=24h
nager.base-url=https://date.nager.at
nager.connect-timeout=2s
nager.read-timeout=5s
```

## Dependencies

| Change | Artifact | Note |
|---|---|---|
| Add | `spring-boot-starter-cache`, `com.github.ben-manes.caffeine:caffeine` | Versions managed by Spring Boot. |
| Add | `spring-boot-starter-validation` | Bean Validation. |
| Add (test) | `org.wiremock:wiremock-standalone:3.13.3` | Shaded jar; avoids clashes with Boot 4's Jetty 12.1 and Jackson 3. |
| Remove | `lombok` and its `annotationProcessorPaths` | Records and constructors replace it. |

## Tests

Fixtures are copies of real Nager responses under `src/test/resources/__files/nager/`.

**`HolidayServiceTest`** (unit, mocked `NagerClient`, fixed `Clock`)

- Feature 1: newest 3 first; a holiday dated today is excluded; future and regional holidays are excluded; on January 5 the result is New Year's Day plus the previous year's last 2; on January 1 all 3 come from the previous year; the previous year is not fetched when 3 have passed this year; fewer than 3 are returned when the data has fewer.
- Feature 2: weekend, regional and non-`Public` holidays are excluded; two holidays on one date count once; counts sort descending and ties by country code; a failed fetch fails with its original exception; countries are fetched in parallel on the given executor.
- Feature 3: only dates in both countries; regional holidays are excluded; several holidays on one date give one entry with all local names, without repeats; dates ascend; no overlap gives an empty list; local names are keyed in request order; both countries are fetched in parallel.

**`CountryCodeTest`** (unit)

- Upper-cases any mix of case; equal and with the same hash code whatever the input case; prints as its code.
- Rejects null, empty, 1 or 3 characters, digits, spaces and non-ASCII letters.

**`NagerClientIT`** (`@SpringBootTest`, WireMock)

- Maps the used fields of a real response.
- 404 → `UnknownCountryException`; 400 → `UnsupportedYearException`; 500 or an unreadable body → `HolidayProviderException`; a response slower than the read timeout → `HolidayProviderTimeoutException`.
- A repeated call is served from the cache: WireMock sees one request. Failures are not cached.

**`HolidayControllerIT`** (`@SpringBootTest`, MockMvc, WireMock)

- Each endpoint returns the documented JSON for the fixtures. `/shared` writes `localNames` in request order.
- Codes are normalized to upper case; repeated `countryCodes` parameters are accepted; a code repeated in any case is counted once and fetched once.
- 50 codes are accepted. With 50 cold countries this also guards against the pinning stall described under Caching.
- 400 for a malformed code or year, a missing parameter, an empty or over-50 code list on `/weekday-counts`, 1 or 3 codes or one repeated code (also differing only in case) on `/shared`, and an unsupported year.
- 404 for an unknown country, also when it is one of several; 502 and 504 for Nager failures, all as `ProblemDetail`.

## Acceptance criteria

- `./mvnw verify` passes, including every test listed above.
- Swagger UI lists the three endpoints with summaries and documented parameters.
- The README explains how to run, test and call the API, and points to this spec for interpretations and design.
- The README's example calls work against the live Nager API.

## Implementation plan

One commit per step; `./mvnw verify` passes after each.

1. `chore`: update `pom.xml` per Dependencies; fill in project name and description and drop the empty Initializr elements; enable Failsafe so `./mvnw verify` runs `*IT` tests; run Mockito as a Java agent in Surefire and Failsafe to remove the self-attach warning; add the configuration above.
2. `feat`: `NagerProperties`, `NagerClientConfig`, `NagerHoliday`, `NagerClient` with caching and error translation, the exceptions; `NagerClientIT`.
3. `feat`: last celebrated holidays: `ClockConfig`, service method, `CelebratedHoliday`, endpoint, `ApiExceptionHandler`, tests.
4. `feat`: weekday holiday counts, with parallel fetching, and tests.
5. `feat`: shared holidays and tests.
6. `docs`: `README.md`: prerequisites, run, test, curl examples, a short design summary linking to this spec.
7. `ci` (deferred, not part of this submission): GitHub Actions workflow running `./mvnw verify` on pushes and pull requests.
