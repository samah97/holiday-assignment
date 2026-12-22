package com.assignment.holiday.client;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

import com.assignment.holiday.dto.CountryCode;
import com.assignment.holiday.exception.HolidayProviderException;
import com.assignment.holiday.exception.HolidayProviderTimeoutException;
import com.assignment.holiday.exception.UnknownCountryException;
import com.assignment.holiday.exception.UnsupportedYearException;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "nager.read-timeout=500ms")
class NagerClientIT {

	private static final String NL_2026_PATH = "/api/v3/PublicHolidays/2026/NL";

	private static final CountryCode NL = new CountryCode("NL");

	@RegisterExtension
	static WireMockExtension nager = WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

	@DynamicPropertySource
	static void nagerBaseUrl(DynamicPropertyRegistry registry) {
		registry.add("nager.base-url", nager::baseUrl);
	}

	private final NagerClient nagerClient;

	private final CacheManager cacheManager;

	NagerClientIT(NagerClient nagerClient, CacheManager cacheManager) {
		this.nagerClient = nagerClient;
		this.cacheManager = cacheManager;
	}

	@BeforeEach
	void clearCache() {
		Objects.requireNonNull(cacheManager.getCache("nagerHolidays")).clear();
	}

	@Test
	void mapsTheUsedFieldsOfANagerResponse() {
		stubNl2026(aResponse().withHeader("Content-Type", "application/json").withBodyFile("nager/NL-2026.json"));

		List<NagerHoliday> holidays = nagerClient.getPublicHolidays(2026, NL);

		assertThat(holidays).hasSize(11)
			.startsWith(
					new NagerHoliday(LocalDate.of(2026, 1, 1), "Nieuwjaarsdag", "New Year's Day", true,
							List.of("Public")),
					new NagerHoliday(LocalDate.of(2026, 4, 3), "Goede Vrijdag", "Good Friday", true,
							List.of("School", "Authorities", "Observance")));
	}

	@Test
	void throwsUnknownCountryWhenNagerReturns404() {
		nager.stubFor(get(urlEqualTo("/api/v3/PublicHolidays/2026/XX")).willReturn(problem(404, "Unknown country code")));

		assertThatThrownBy(() -> nagerClient.getPublicHolidays(2026, new CountryCode("XX")))
			.isInstanceOf(UnknownCountryException.class)
			.hasMessage("Unknown country code: XX");
	}

	@Test
	void throwsUnsupportedYearWhenNagerReturns400() {
		nager.stubFor(get(urlEqualTo("/api/v3/PublicHolidays/1900/NL"))
			.willReturn(problem(400, "One or more validation errors occurred.")));

		assertThatThrownBy(() -> nagerClient.getPublicHolidays(1900, NL)).isInstanceOf(UnsupportedYearException.class)
			.hasMessage("Year 1900 is not supported");
	}

	@Test
	void throwsProviderExceptionWhenNagerFails() {
		stubNl2026(serverError());

		assertThatThrownBy(() -> nagerClient.getPublicHolidays(2026, NL))
			.isExactlyInstanceOf(HolidayProviderException.class);
	}

	@Test
	void throwsProviderExceptionWhenResponseIsUnreadable() {
		stubNl2026(okJson("not json"));

		assertThatThrownBy(() -> nagerClient.getPublicHolidays(2026, NL))
			.isExactlyInstanceOf(HolidayProviderException.class);
	}

	@Test
	void throwsTimeoutWhenNagerIsSlowerThanTheReadTimeout() {
		stubNl2026(okJson("[]").withFixedDelay(1_000));

		assertThatThrownBy(() -> nagerClient.getPublicHolidays(2026, NL))
			.isInstanceOf(HolidayProviderTimeoutException.class);
	}

	@Test
	void servesRepeatedCallsFromTheCache() {
		stubNl2026(okJson("[]"));

		nagerClient.getPublicHolidays(2026, NL);
		nagerClient.getPublicHolidays(2026, NL);

		nager.verify(1, getRequestedFor(urlEqualTo(NL_2026_PATH)));
	}

	@Test
	void doesNotCacheFailures() {
		stubNl2026(serverError());

		assertThatThrownBy(() -> nagerClient.getPublicHolidays(2026, NL)).isInstanceOf(HolidayProviderException.class);
		assertThatThrownBy(() -> nagerClient.getPublicHolidays(2026, NL)).isInstanceOf(HolidayProviderException.class);

		nager.verify(2, getRequestedFor(urlEqualTo(NL_2026_PATH)));
	}

	private static void stubNl2026(ResponseDefinitionBuilder response) {
		nager.stubFor(get(urlEqualTo(NL_2026_PATH)).willReturn(response));
	}

	private static ResponseDefinitionBuilder problem(int status, String title) {
		return aResponse().withStatus(status)
			.withHeader("Content-Type", "application/problem+json")
			.withBody("{\"title\":\"%s\",\"status\":%d}".formatted(title, status));
	}

}
