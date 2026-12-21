package com.assignment.holiday.controller;

import java.util.List;
import java.util.Locale;

import com.assignment.holiday.dto.CelebratedHoliday;
import com.assignment.holiday.service.HolidayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Holidays")
public class HolidayController {

	private static final String COUNTRY_CODE_PATTERN = "[A-Za-z]{2}";

	private static final String COUNTRY_CODE_MESSAGE = "must be 2 letters (ISO 3166-1 alpha-2)";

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
			@PathVariable @Pattern(regexp = COUNTRY_CODE_PATTERN, message = COUNTRY_CODE_MESSAGE) String countryCode) {
		return holidayService.getLastCelebratedHolidays(normalize(countryCode));
	}

	private static String normalize(String countryCode) {
		return countryCode.toUpperCase(Locale.ROOT);
	}

}
