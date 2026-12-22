# Holiday API

A Spring Boot REST service that answers three questions about public holidays, using data from the [Nager.Date API](https://date.nager.at/Api):

1. The last 3 holidays celebrated in a country.
2. For a year and several countries, the number of public holidays that do not fall on a weekend, per country, sorted descending.
3. For a year and two countries, the dates celebrated in both, with each country's local names.

## Run

Requires JDK 21. The Maven Wrapper (`./mvnw`, or `mvnw.cmd` on Windows) downloads Maven on first use.

```bash
./mvnw spring-boot:run
```

The API listens on http://localhost:8080; Swagger UI at http://localhost:8080/swagger-ui.html documents every endpoint and parameter. Settings such as the Nager URL and timeouts are in [application.properties](src/main/resources/application.properties).

## Test

```bash
./mvnw verify
```

Runs the unit and integration tests. Nager is stubbed with WireMock, so the tests need no network.

## API

```bash
curl http://localhost:8080/api/v1/countries/NL/holidays/last-celebrated
curl "http://localhost:8080/api/v1/holidays/weekday-counts?year=2026&countryCodes=NL,BE,DE"
curl "http://localhost:8080/api/v1/holidays/shared?year=2026&countryCodes=NL,BE"
```

Country codes are ISO 3166-1 alpha-2, in any case. Only nationwide holidays count; regional ones are excluded. Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details.

## Design

[specs.md](specs.md) holds the API contract, how the assignment's open points are interpreted, and the design. In short:

- Each `(year, country)` response from Nager is cached in process (Caffeine, 24 hours).
- Requests about several countries fetch them in parallel on virtual threads.
- Each feature is a single pass over each country's holidays (at most about 35 a year) plus a sort; specs.md gives the exact complexity.
