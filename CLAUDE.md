# Holiday API

Spring Boot REST service that answers holiday questions using the public [Nager.Date API](https://date.nager.at/Api):

1. The last 3 celebrated holidays of a country (date and name).
2. For a year and several countries, the number of public holidays not falling on a weekend, per country, sorted descending.
3. For a year and two countries, the deduplicated dates celebrated in both, with each country's local name.

## Commands

- Build and run all tests: `./mvnw verify`
- One test class: `./mvnw test -Dtest=ClassName`; one method: `-Dtest=ClassName#methodName`
- Run locally: `./mvnw spring-boot:run`, then Swagger UI at http://localhost:8080/swagger-ui.html
- Always use the wrapper `./mvnw`, never a global `mvn`.

## Stack

- Java 21, Spring Boot 4.2 (Spring Framework 7), Maven.
- Nager.Date API **v3**: `GET /api/v3/PublicHolidays/{year}/{countryCode}`. Do not migrate to v4: it has no `localName`, which feature 3 needs.
- Outbound HTTP: `RestClient`. Not `RestTemplate`, not `WebClient` (no reactive stack).
- Caching: Caffeine through Spring's `@Cacheable`, in-process.
- API docs: springdoc-openapi (Swagger UI).

## Architecture

Package by layer under `com.assignment.holiday`:

- `controller`: HTTP only. Request mapping, validation, response records. No business logic.
- `service`: business logic, unit-tested without a Spring context.
- `client`: Nager integration (`RestClient` calls and Nager DTOs). The only package that knows Nager exists.
- `config`: `@Configuration` classes and `@ConfigurationProperties` records.

Dependencies flow `controller → service → client`. Controllers return this API's own response records, never Nager DTOs.

## API conventions

- All endpoints under `/api/v1/`, JSON only, each with an OpenAPI summary and documented parameters.
- Validate input in the controller with Bean Validation. Country codes are ISO 3166-1 alpha-2.
- Errors are RFC 9457 `ProblemDetail` responses from a single `@RestControllerAdvice`. Never expose stack traces or Nager's raw error body.

## Performance (an assignment review criterion)

- Fetch each `(year, countryCode)` from Nager at most once per request; the cache serves repeats.
- `@Cacheable` goes on the public `client` method that calls Nager. Spring's proxy ignores self-invocation.
- Prefer single passes and set/map lookups over nested loops and needless intermediate collections.
- Nager calls have explicit connect and read timeouts.

## Code style

- Records for DTOs and value objects.
- Constructor injection into `final` fields. No field injection, no `@Autowired`.
- No Lombok. Logging through SLF4J (`LoggerFactory.getLogger`) with parameterized messages. No `System.out` or `printStackTrace`.
- Time: inject `java.time.Clock`. Never call `LocalDate.now()` or `Instant.now()` without it, so tests stay deterministic.
- Nager base URL, timeouts and cache settings live in `application.properties`, bound to `@ConfigurationProperties` records. No hard-coded URLs.
- Keep comments and Javadoc minimal: a comment explains why, never what, and never outweighs the code it describes. No tutorial-style comments, no commented-out code.

## Testing

- Every behaviour change ships with tests.
- Unit tests (JUnit 5, Mockito, AssertJ) for services and mapping logic, with a fixed `Clock`.
- Integration tests: `@SpringBootTest` with WireMock stubbing Nager, through the real HTTP stack. Tests never call the real Nager API.
- No Testcontainers.

## Definition of done

1. `./mvnw verify` passes.
2. New behaviour is covered by unit and integration tests.
3. `README.md` is updated when run instructions, endpoints or configuration change.

## Git

- Small, focused commits in Conventional Commits format (`feat:`, `fix:`, `test:`, `docs:`, `refactor:`, `chore:`).

## Out of scope for this phase

- Security and authentication. Do not add Spring Security.
- External infrastructure such as Redis, databases or brokers. A single instance serves data that rarely changes, so in-process Caffeine is enough.

## Ask before

- Deviating from any decision in this file.
- Adding a dependency the current spec does not list.
- Changing the public API contract (paths, parameters, response shapes).
