package com.assignment.holiday.controller;

import java.util.List;
import java.util.SequencedSet;

import com.assignment.holiday.dto.CelebratedHoliday;
import com.assignment.holiday.dto.CountryCode;
import com.assignment.holiday.dto.SharedHoliday;
import com.assignment.holiday.dto.WeekdayHolidayCount;
import com.assignment.holiday.service.HolidayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Holidays")
public class HolidayController {

	private static final int MAX_COUNTRY_CODES = 50;

	private static final String TWO_DISTINCT_CODES_MESSAGE = "must be 2 distinct codes";

	private final HolidayService holidayService;

	public HolidayController(HolidayService holidayService) {
		this.holidayService = holidayService;
	}

	@GetMapping("/countries/{countryCode}/holidays/last-celebrated")
	@Operation(summary = "Last 3 celebrated holidays of a country",
			description = "Nationwide holidays before today, newest first. "
					+ "When fewer than 3 have passed this year, the rest come from the previous year.")
	public List<CelebratedHoliday> getLastCelebratedHolidays(
			@Parameter(description = "ISO 3166-1 alpha-2 country code, case-insensitive", example = "NL")
			@PathVariable CountryCode countryCode) {
		return holidayService.getLastCelebratedHolidays(countryCode);
	}

	@GetMapping("/holidays/weekday-counts")
	@Operation(summary = "Public holidays falling on weekdays, per country",
			description = "Nationwide public holidays from Monday to Friday, counted as distinct dates. "
					+ "Sorted by count descending, then by country code.")
	public List<WeekdayHolidayCount> getWeekdayHolidayCounts(
			@Parameter(description = "Calendar year", example = "2026") @RequestParam int year,
			@Parameter(description = "1 to " + MAX_COUNTRY_CODES + " ISO 3166-1 alpha-2 country codes, "
					+ "case-insensitive, comma-separated or repeated; duplicates are ignored", example = "NL,BE,DE")
			@RequestParam @Size(min = 1, max = MAX_COUNTRY_CODES) SequencedSet<CountryCode> countryCodes) {
		return holidayService.getWeekdayHolidayCounts(year, countryCodes);
	}

	@GetMapping("/holidays/shared")
	@Operation(summary = "Holidays celebrated in both of two countries",
			description = "Dates on which both countries have a nationwide holiday, ascending, each once, "
					+ "with each country's local names keyed by country code in request order.")
	public List<SharedHoliday> getSharedHolidays(
			@Parameter(description = "Calendar year", example = "2026") @RequestParam int year,
			@Parameter(description = "2 distinct ISO 3166-1 alpha-2 country codes, "
					+ "case-insensitive, comma-separated or repeated; duplicates are ignored", example = "NL,BE")
			@RequestParam @Size(min = 2, max = 2,
					message = TWO_DISTINCT_CODES_MESSAGE) SequencedSet<CountryCode> countryCodes) {
		return holidayService.getSharedHolidays(year, countryCodes.getFirst(), countryCodes.getLast());
	}

}
