package com.assignment.holiday.controller;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "nager.read-timeout=500ms")
@AutoConfigureMockMvc
class HolidayControllerIT {

	private static final String LAST_CELEBRATED = "/api/v1/countries/{countryCode}/holidays/last-celebrated";

	private static final String WEEKDAY_COUNTS = "/api/v1/holidays/weekday-counts";

	private static final String SHARED = "/api/v1/holidays/shared";

	private static final String NAGER_NL_2026 = "/api/v3/PublicHolidays/2026/NL";

	private static final String NAGER_ERROR_BODY = "{\"title\":\"Nager internal detail\"}";

	@RegisterExtension
	static WireMockExtension nager = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

	@DynamicPropertySource
	static void nagerBaseUrl(DynamicPropertyRegistry registry) {
		registry.add("nager.base-url", nager::baseUrl);
	}

	private final MockMvcTester mvc;

	private final CacheManager cacheManager;

	HolidayControllerIT(MockMvcTester mvc, CacheManager cacheManager) {
		this.mvc = mvc;
		this.cacheManager = cacheManager;
	}

	@BeforeEach
	void clearCache() {
		Objects.requireNonNull(cacheManager.getCache("nagerHolidays")).clear();
	}

	@Test
	void returnsTheLastThreeCelebratedHolidays() {
		stubNager("NL", fixture("NL"));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "NL")).hasStatusOk()
			.hasContentType(MediaType.APPLICATION_JSON)
			.bodyJson()
			.isStrictlyEqualTo("""
					[
					  { "date": "2026-05-25", "name": "Whit Monday" },
					  { "date": "2026-05-24", "name": "Pentecost" },
					  { "date": "2026-05-14", "name": "Ascension Day" }
					]
					""");
	}

	@Test
	void requestsTheUpperCaseCountryCodeFromNager() {
		stubNager("NL", fixture("NL"));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "nl")).hasStatusOk();

		nager.verify(getRequestedFor(urlEqualTo(NAGER_NL_2026)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "N", "NLD", "N1" })
	void rejectsAMalformedCountryCode(String countryCode) {
		assertThat(mvc.get().uri(LAST_CELEBRATED, countryCode)).hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_REQUEST, "countryCode must be 2 letters (ISO 3166-1 alpha-2)"));

		nager.verify(0, anyRequestedFor(anyUrl()));
	}

	@Test
	void returnsNotFoundForAnUnknownCountry() {
		stubNager("XX", nagerError(404));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "XX")).hasStatus(HttpStatus.NOT_FOUND)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.NOT_FOUND, "Unknown country code: XX"));
	}

	@Test
	void returnsBadGatewayWhenNagerFails() {
		stubNager("NL", serverError().withBody(NAGER_ERROR_BODY));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "NL")).hasStatus(HttpStatus.BAD_GATEWAY)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_GATEWAY, "Holiday provider failed for NL 2026"));
	}

	@Test
	void returnsGatewayTimeoutWhenNagerIsTooSlow() {
		stubNager("NL", okJson("[]").withFixedDelay(1_000));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "NL")).hasStatus(HttpStatus.GATEWAY_TIMEOUT)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.GATEWAY_TIMEOUT, "Holiday provider timed out for NL 2026"));
	}

	@Test
	void returnsTheWeekdayHolidayCountsSortedDescending() {
		stubNager("NL", fixture("NL"));
		stubNager("BE", fixture("BE"));
		stubNager("DE", fixture("DE"));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=NL,BE,DE")).hasStatusOk()
			.hasContentType(MediaType.APPLICATION_JSON)
			.bodyJson()
			.isStrictlyEqualTo("""
					[
					  { "countryCode": "BE", "weekdayHolidays": 8 },
					  { "countryCode": "DE", "weekdayHolidays": 7 },
					  { "countryCode": "NL", "weekdayHolidays": 6 }
					]
					""");
	}

	@Test
	void normalizesAndDeduplicatesRepeatedCountryCodes() {
		stubNager("NL", fixture("NL"));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=nl&countryCodes=NL")).hasStatusOk()
			.bodyJson()
			.isStrictlyEqualTo("""
					[ { "countryCode": "NL", "weekdayHolidays": 6 } ]
					""");

		nager.verify(1, getRequestedFor(urlEqualTo(NAGER_NL_2026)));
	}

	@Test
	void acceptsFiftyCountryCodes() {
		nager.stubFor(get(urlPathMatching("/api/v3/PublicHolidays/2026/[A-Z]{2}")).willReturn(okJson("[]")));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=" + countryCodes(50))).hasStatusOk()
			.bodyJson()
			.extractingPath("$")
			.asArray()
			.hasSize(50);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
			countryCodes=NL                  | Required parameter 'year' is not present.
			year=2026                        | Required parameter 'countryCodes' is not present.
			year=20x6&countryCodes=NL        | Failed to convert 'year' with value: '20x6'
			year=2026&countryCodes=NL,N1,BEL | countryCodes must be 2 letters (ISO 3166-1 alpha-2)
			year=2026&countryCodes=          | countryCodes size must be between 1 and 50
			""")
	void rejectsAMissingOrMalformedWeekdayCountsParameter(String query, String detail) {
		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?" + query)).hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_REQUEST, detail));

		nager.verify(0, anyRequestedFor(anyUrl()));
	}

	@Test
	void rejectsMoreThanFiftyCountryCodes() {
		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=" + countryCodes(51)))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_REQUEST, "countryCodes size must be between 1 and 50"));

		nager.verify(0, anyRequestedFor(anyUrl()));
	}

	@Test
	void rejectsAYearNagerDoesNotSupport() {
		stubNager(1900, "NL", nagerError(400));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=1900&countryCodes=NL")).hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_REQUEST, "Year 1900 is not supported"));
	}

	@Test
	void returnsNotFoundWhenOneOfSeveralCountriesIsUnknown() {
		stubNager("NL", fixture("NL"));
		stubNager("XX", nagerError(404));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=NL,XX")).hasStatus(HttpStatus.NOT_FOUND)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.NOT_FOUND, "Unknown country code: XX"));
	}

	@Test
	void returnsBadGatewayWhenNagerFailsForOneOfSeveralCountries() {
		stubNager("NL", fixture("NL"));
		stubNager("BE", serverError().withBody(NAGER_ERROR_BODY));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=NL,BE")).hasStatus(HttpStatus.BAD_GATEWAY)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_GATEWAY, "Holiday provider failed for BE 2026"));
	}

	@Test
	void returnsGatewayTimeoutWhenNagerIsTooSlowForOneOfSeveralCountries() {
		stubNager("NL", fixture("NL"));
		stubNager("BE", okJson("[]").withFixedDelay(1_000));

		assertThat(mvc.get().uri(WEEKDAY_COUNTS + "?year=2026&countryCodes=NL,BE"))
			.hasStatus(HttpStatus.GATEWAY_TIMEOUT)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.GATEWAY_TIMEOUT, "Holiday provider timed out for BE 2026"));
	}

	@Test
	void returnsTheHolidaysBothCountriesCelebrate() {
		stubNager("NL", fixture("NL"));
		stubNager("BE", fixture("BE"));

		assertThat(mvc.get().uri(SHARED + "?year=2026&countryCodes=NL,BE")).hasStatusOk()
			.hasContentType(MediaType.APPLICATION_JSON)
			.bodyJson()
			.isStrictlyEqualTo("""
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
					""");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			NL,BE | {"NL":["Nieuwjaarsdag"],"BE":["Nieuwjaar"]}
			BE,NL | {"BE":["Nieuwjaar"],"NL":["Nieuwjaarsdag"]}
			""")
	void keysTheLocalNamesInRequestOrder(String countryCodes, String firstLocalNames) {
		stubNager("NL", fixture("NL"));
		stubNager("BE", fixture("BE"));

		assertThat(mvc.get().uri(SHARED + "?year=2026&countryCodes=" + countryCodes)).hasStatusOk()
			.bodyText()
			.startsWith("[{\"date\":\"2026-01-01\",\"localNames\":" + firstLocalNames + "}");
	}

	@Test
	void normalizesAndDeduplicatesRepeatedSharedCountryCodes() {
		stubNager("NL", fixture("NL"));
		stubNager("BE", fixture("BE"));

		assertThat(mvc.get().uri(SHARED + "?year=2026&countryCodes=nl&countryCodes=be&countryCodes=NL"))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$")
			.asArray()
			.hasSize(8);

		nager.verify(1, getRequestedFor(urlEqualTo(NAGER_NL_2026)));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
			countryCodes=NL,BE              | Required parameter 'year' is not present.
			year=2026                       | Required parameter 'countryCodes' is not present.
			year=20x6&countryCodes=NL,BE    | Failed to convert 'year' with value: '20x6'
			year=2026&countryCodes=NL,B1    | countryCodes must be 2 letters (ISO 3166-1 alpha-2)
			year=2026&countryCodes=NL       | countryCodes must be 2 distinct codes
			year=2026&countryCodes=NL,BE,DE | countryCodes must be 2 distinct codes
			year=2026&countryCodes=NL,NL    | countryCodes must be 2 distinct codes
			year=2026&countryCodes=NL,nl    | countryCodes must be 2 distinct codes
			""")
	void rejectsAMissingOrMalformedSharedHolidaysParameter(String query, String detail) {
		assertThat(mvc.get().uri(SHARED + "?" + query)).hasStatus(HttpStatus.BAD_REQUEST)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_REQUEST, detail));

		nager.verify(0, anyRequestedFor(anyUrl()));
	}

	@Test
	void returnsNotFoundWhenOneOfTheSharedHolidaysCountriesIsUnknown() {
		stubNager("NL", fixture("NL"));
		stubNager("XX", nagerError(404));

		assertThat(mvc.get().uri(SHARED + "?year=2026&countryCodes=NL,XX")).hasStatus(HttpStatus.NOT_FOUND)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.NOT_FOUND, "Unknown country code: XX"));
	}

	private static void stubNager(String countryCode, ResponseDefinitionBuilder response) {
		stubNager(2026, countryCode, response);
	}

	private static void stubNager(int year, String countryCode, ResponseDefinitionBuilder response) {
		nager.stubFor(get(urlEqualTo("/api/v3/PublicHolidays/%d/%s".formatted(year, countryCode))).willReturn(response));
	}

	private static ResponseDefinitionBuilder fixture(String countryCode) {
		return aResponse().withHeader("Content-Type", "application/json")
			.withBodyFile("nager/%s-2026.json".formatted(countryCode));
	}

	private static ResponseDefinitionBuilder nagerError(int status) {
		return aResponse().withStatus(status)
			.withHeader("Content-Type", "application/problem+json")
			.withBody(NAGER_ERROR_BODY);
	}

	private static String countryCodes(int count) {
		return IntStream.range(0, count)
			.mapToObj(i -> "%c%c".formatted('A' + i / 26, 'A' + i % 26))
			.collect(Collectors.joining(","));
	}

	private static String problem(HttpStatus status, String detail) {
		return """
				{ "title": "%s", "status": %d, "detail": "%s" }
				""".formatted(status.getReasonPhrase(), status.value(), detail);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClockConfig {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC);
		}

	}

}
