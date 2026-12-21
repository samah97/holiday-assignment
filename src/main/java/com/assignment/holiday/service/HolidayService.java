package com.assignment.holiday.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.assignment.holiday.client.NagerClient;
import com.assignment.holiday.client.NagerHoliday;
import com.assignment.holiday.dto.CelebratedHoliday;

import org.springframework.stereotype.Service;

@Service
public class HolidayService {

	private static final int LAST_CELEBRATED_COUNT = 3;

	private final NagerClient nagerClient;

	private final Clock clock;

	public HolidayService(NagerClient nagerClient, Clock clock) {
		this.nagerClient = nagerClient;
		this.clock = clock;
	}

	public List<CelebratedHoliday> getLastCelebratedHolidays(String countryCode) {
		LocalDate today = LocalDate.now(clock);
		List<CelebratedHoliday> thisYear = celebratedBefore(today, today.getYear(), countryCode, LAST_CELEBRATED_COUNT);
		if (thisYear.size() == LAST_CELEBRATED_COUNT) {
			return thisYear;
		}
		List<CelebratedHoliday> previousYear = celebratedBefore(today, today.getYear() - 1, countryCode,
				LAST_CELEBRATED_COUNT - thisYear.size());
		return Stream.concat(thisYear.stream(), previousYear.stream()).toList();
	}

	private List<CelebratedHoliday> celebratedBefore(LocalDate today, int year, String countryCode, int limit) {
		return nagerClient.getPublicHolidays(year, countryCode)
			.stream()
			.filter(NagerHoliday::global)
			.filter(holiday -> holiday.date().isBefore(today))
			.sorted(Comparator.comparing(NagerHoliday::date).reversed())
			.limit(limit)
			.map(holiday -> new CelebratedHoliday(holiday.date(), holiday.name()))
			.toList();
	}

}
