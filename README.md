# Holiday API

A Spring Boot REST service that answers three questions about public holidays, using data from the [Nager.Date API](https://date.nager.at/Api):

1. The last 3 holidays celebrated in a country.
2. For a year and several countries, the number of public holidays that do not fall on a weekend, per country.
3. For a year and two countries, the dates celebrated in both, with each country's local names.

The full contract and the design decisions are in [specs.md](specs.md).

## Requirements

- JDK 21.
- Nothing else to install: the Maven Wrapper (`./mvnw`, or `mvnw.cmd` on Windows) downloads Maven on first use.
- Internet access to `date.nager.at` to run the application. The tests do not need it.

## Run

```bash
./mvnw spring-boot:run
```

The API listens on http://localhost:8080. Swagger UI: http://localhost:8080/swagger-ui.html; OpenAPI document: http://localhost:8080/v3/api-docs.

To run the packaged jar instead:

```bash
./mvnw package
```

```bash
java -jar target/holiday-0.0.1-SNAPSHOT.jar
```

## Test

```bash
./mvnw verify
```

This runs the unit tests (`*Test`, Surefire) and the integration tests (`*IT`, Failsafe). The integration tests start the application and stub Nager with WireMock using recorded responses; no test calls the real Nager API.

One test class:

```bash
./mvnw test -Dtest=HolidayServiceTest
```

```bash
./mvnw verify -Dit.test=HolidayControllerIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false
```

## API

All endpoints are `GET`, under `/api/v1`, and return JSON. Country codes are ISO 3166-1 alpha-2 in any case (`nl` = `NL`). A list of codes is comma-separated (`countryCodes=NL,BE`) or repeated (`countryCodes=NL&countryCodes=BE`).

### Last 3 celebrated holidays

`GET /api/v1/countries/{countryCode}/holidays/last-celebrated`

The 3 most recent nationwide holidays before today, newest first.

```bash
curl http://localhost:8080/api/v1/countries/NL/holidays/last-celebrated
```

Response on 22 December 2026:

```json
[
  { "date": "2026-05-25", "name": "Whit Monday" },
  { "date": "2026-05-24", "name": "Pentecost" },
  { "date": "2026-05-14", "name": "Ascension Day" }
]
```

### Weekday holiday counts

`GET /api/v1/holidays/weekday-counts?year={year}&countryCodes={codes}`

For 1 to 50 countries, the number of nationwide public holidays from Monday to Friday. Sorted by count descending, then by country code.

```bash
curl "http://localhost:8080/api/v1/holidays/weekday-counts?year=2026&countryCodes=NL,BE,DE"
```

```json
[
  { "countryCode": "BE", "weekdayHolidays": 8 },
  { "countryCode": "DE", "weekdayHolidays": 7 },
  { "countryCode": "NL", "weekdayHolidays": 6 }
]
```

### Shared holidays

`GET /api/v1/holidays/shared?year={year}&countryCodes={code1},{code2}`

For exactly 2 distinct countries (a repeated code counts once), the dates on which both have a nationwide holiday, ascending, each date once. `localNames` is keyed by country code, in request order.

```bash
curl "http://localhost:8080/api/v1/holidays/shared?year=2026&countryCodes=NL,BE"
```

```json
[
  { "date": "2026-01-01", "localNames": { "NL": ["Nieuwjaarsdag"], "BE": ["Nieuwjaar"] } },
  { "date": "2026-04-03", "localNames": { "NL": ["Goede Vrijdag"], "BE": ["Goede Vrijdag"] } },
  { "date": "2026-04-05", "localNames": { "NL": ["Eerste Paasdag"], "BE": ["Pasen"] } },
  { "date": "2026-04-06", "localNames": { "NL": ["Tweede Paasdag"], "BE": ["Paasmaandag"] } },
  { "date": "2026-05-14", "localNames": { "NL": ["Hemelvaartsdag"], "BE": ["Onze Lieve Heer hemel"] } },
  { "date": "2026-05-25", "localNames": { "NL": ["Tweede Pinksterdag"], "BE": ["Pinkstermaandag"] } },
  { "date": "2026-12-25", "localNames": { "NL": ["Eerste Kerstdag"], "BE": ["Kerstdag"] } },
  { "date": "2026-12-26", "localNames": { "NL": ["Tweede Kerstdag"], "BE": ["Boxing Day"] } }
]
```

### Errors

Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details (`application/problem+json`) that name the offending parameter or country code.

| Status | When |
|---|---|
| 400 | A parameter is missing, malformed or breaks its rule, or Nager does not support the year. |
| 404 | A country code is unknown. In a list, one unknown code fails the request. |
| 502 | Nager is unreachable, answers with an error or sends an unreadable response. |
| 504 | Nager does not answer within the read timeout. |

```bash
curl "http://localhost:8080/api/v1/holidays/shared?year=2026&countryCodes=NL,nl"
```

```json
{ "detail": "countryCodes must be 2 distinct codes", "status": 400, "title": "Bad Request" }
```

## Interpretations

The assignment leaves some points open. The API resolves them as follows.

| # | Rule | Reason |
|---|---|---|
| I1 | Only nationwide holidays (`global: true`) count, in all three endpoints. | A holiday in one state or canton is not a holiday of the country. Without this rule, results for DE, CH and ES are dominated by regional entries. |
| I2 | Weekday counts include only holidays whose `types` include `Public`. The other endpoints accept every type. | The question for weekday counts says "public holidays"; the others say "holidays". |
| I3 | "Celebrated" means before today, in the server's time zone. A holiday dated today is still in progress and is excluded. | "Celebrated" is past tense. |
| I4 | The weekend is Saturday and Sunday for every country. | Nager v3 has no weekend data per country. |
| I5 | Weekday counts count distinct dates: two holidays on one weekday count once. | The count is of days off. |
| I6 | Shared holidays list each date once. A country with several holidays on a date lists all their local names, without repeats. | The question asks for a deduplicated list of dates. |
| I7 | Last celebrated holidays return the English `name`; shared holidays return `localName`. | Matches the wording of each question. |
| I8 | Last celebrated holidays cross the year boundary: when fewer than 3 holidays of this year have passed, the rest come from the previous year. | On 5 January only New Year's Day has passed. Every Nager country has at least 3 nationwide holidays a year. |

## Design

- **Layers.** `controller` (HTTP and validation) → `service` (`HolidayService`, all business logic) → `client` (`NagerClient`, the only class that calls Nager). Response records live in `dto`; exceptions and the single `@RestControllerAdvice` in `exception`; configuration in `config`.
- **Country codes.** Requests bind codes to the `CountryCode` value object, which accepts only 2 letters and upper-cases them. `nl` and `NL` are then the same code everywhere: in a list, where duplicates collapse, and in the cache key.
- **Nager API v3.** `GET /api/v3/PublicHolidays/{year}/{countryCode}`. Version 4 has no `localName`, which shared holidays need.
- **Caching.** `NagerClient` caches each `(year, countryCode)` response in Caffeine for 24 hours (at most 1000 entries); past years never change and 24 hours picks up corrections to the current one. Failures are not cached. The cache does not use `sync = true`: Caffeine would then call Nager inside a lock, which pins virtual threads on Java 21 and can stall parallel fetches until they time out.
- **Parallel fetching.** Weekday counts and shared holidays fetch their countries concurrently on virtual threads, so a request with cold caches costs about one Nager round trip instead of one per country. Each `(year, countryCode)` is fetched at most once per request. The first failure in request order fails the request with its original error.
- **Complexity.** With n holidays per country and year (at most about 35): last celebrated holidays filter and sort once, O(n log n); weekday counts make one pass per country into a set of dates, O(n) each; shared holidays index both countries by date in a map and sort the s shared dates, O(n + s log s).
- **Resilience.** Nager calls have connect and read timeouts. Nager's own error bodies are never passed on to clients.
- **Testability.** Today comes from an injected `Clock`, so date-dependent logic is tested with fixed dates.

## Configuration

Settings are in [application.properties](src/main/resources/application.properties) and can be overridden with standard Spring Boot means, such as a command-line argument (`--nager.read-timeout=10s`) or an environment variable (`NAGER_READ_TIMEOUT=10s`).

| Property | Default | Purpose |
|---|---|---|
| `server.port` | `8080` | HTTP port. |
| `nager.base-url` | `https://date.nager.at` | Nager API base URL. |
| `nager.connect-timeout` | `2s` | Connect timeout for Nager calls. |
| `nager.read-timeout` | `5s` | Read timeout for Nager calls. |
| `spring.cache.caffeine.spec` | `maximumSize=1000,expireAfterWrite=24h` | Cache size and lifetime. |

## Out of scope

Authentication, rate limiting, persistence, pagination, retries and circuit breakers, country-specific weekends, and holidays of a single subdivision.

Holiday data comes from [Nager.Date](https://date.nager.at).
