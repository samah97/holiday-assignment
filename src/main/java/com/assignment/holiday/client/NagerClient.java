package com.assignment.holiday.client;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.List;

import com.assignment.holiday.dto.CountryCode;
import com.assignment.holiday.exception.HolidayProviderException;
import com.assignment.holiday.exception.HolidayProviderTimeoutException;
import com.assignment.holiday.exception.UnknownCountryException;
import com.assignment.holiday.exception.UnsupportedYearException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class NagerClient {

	private static final Logger log = LoggerFactory.getLogger(NagerClient.class);

	private static final String PUBLIC_HOLIDAYS_PATH = "/api/v3/PublicHolidays/{year}/{countryCode}";

	private final RestClient restClient;

	public NagerClient(RestClient nagerRestClient) {
		this.restClient = nagerRestClient;
	}

	// Not sync: Caffeine would make the call inside a map lock, which pins virtual threads on Java 21.
	@Cacheable("nagerHolidays")
	public List<NagerHoliday> getPublicHolidays(int year, CountryCode countryCode) {
		log.debug("Fetching public holidays for {} {}", countryCode, year);
		try {
			NagerHoliday[] holidays = restClient.get()
				.uri(PUBLIC_HOLIDAYS_PATH, year, countryCode.value())
				.retrieve()
				.onStatus(status -> status.isSameCodeAs(HttpStatus.NOT_FOUND), (request, response) -> {
					throw new UnknownCountryException(countryCode.value());
				})
				.onStatus(status -> status.isSameCodeAs(HttpStatus.BAD_REQUEST), (request, response) -> {
					throw new UnsupportedYearException(year);
				})
				.body(NagerHoliday[].class);
			return (holidays != null) ? List.of(holidays) : List.of();
		}
		catch (ResourceAccessException ex) {
			if (ex.contains(HttpTimeoutException.class) || ex.contains(SocketTimeoutException.class)) {
				throw new HolidayProviderTimeoutException(failureMessage("timed out", year, countryCode), ex);
			}
			throw new HolidayProviderException(failureMessage("is unreachable", year, countryCode), ex);
		}
		catch (RestClientException ex) {
			throw new HolidayProviderException(failureMessage("failed", year, countryCode), ex);
		}
	}

	private static String failureMessage(String problem, int year, CountryCode countryCode) {
		return "Holiday provider %s for %s %d".formatted(problem, countryCode, year);
	}

}
