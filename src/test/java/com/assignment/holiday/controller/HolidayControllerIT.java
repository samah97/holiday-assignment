package com.assignment.holiday.controller;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Objects;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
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
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "nager.read-timeout=500ms")
@AutoConfigureMockMvc
class HolidayControllerIT {

	private static final String LAST_CELEBRATED = "/api/v1/countries/{countryCode}/holidays/last-celebrated";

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
		stubNl2026(nl2026Fixture());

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
		stubNl2026(nl2026Fixture());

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
		nager.stubFor(get(urlEqualTo("/api/v3/PublicHolidays/2026/XX"))
			.willReturn(aResponse().withStatus(404)
				.withHeader("Content-Type", "application/problem+json")
				.withBody(NAGER_ERROR_BODY)));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "XX")).hasStatus(HttpStatus.NOT_FOUND)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.NOT_FOUND, "Unknown country code: XX"));
	}

	@Test
	void returnsBadGatewayWhenNagerFails() {
		stubNl2026(serverError().withBody(NAGER_ERROR_BODY));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "NL")).hasStatus(HttpStatus.BAD_GATEWAY)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.BAD_GATEWAY, "Holiday provider failed for NL 2026"));
	}

	@Test
	void returnsGatewayTimeoutWhenNagerIsTooSlow() {
		stubNl2026(okJson("[]").withFixedDelay(1_000));

		assertThat(mvc.get().uri(LAST_CELEBRATED, "NL")).hasStatus(HttpStatus.GATEWAY_TIMEOUT)
			.hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
			.bodyJson()
			.isStrictlyEqualTo(problem(HttpStatus.GATEWAY_TIMEOUT, "Holiday provider timed out for NL 2026"));
	}

	private static void stubNl2026(ResponseDefinitionBuilder response) {
		nager.stubFor(get(urlEqualTo(NAGER_NL_2026)).willReturn(response));
	}

	private static ResponseDefinitionBuilder nl2026Fixture() {
		return aResponse().withHeader("Content-Type", "application/json").withBodyFile("nager/NL-2026.json");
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
