package com.assignment.holiday.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import com.assignment.holiday.client.NagerClient;
import com.assignment.holiday.client.NagerHoliday;
import com.assignment.holiday.dto.CelebratedHoliday;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HolidayServiceTest {

	private static final String NL = "NL";

	private static final List<NagerHoliday> NL_2026 = List.of(
			holiday("2026-01-01", "New Year's Day"),
			holiday("2026-04-27", "King's Day"),
			holiday("2026-05-14", "Ascension Day"),
			holiday("2026-05-25", "Whit Monday"),
			holiday("2026-05-24", "Pentecost"),
			holiday("2026-12-25", "Christmas Day"),
			holiday("2026-12-26", "St. Stephen's Day"));

	private static final List<NagerHoliday> NL_2027 = List.of(
			holiday("2027-01-01", "New Year's Day"),
			holiday("2027-04-27", "King's Day"));

	private final NagerClient nagerClient;

	HolidayServiceTest(@Mock NagerClient nagerClient) {
		this.nagerClient = nagerClient;
	}

	@Test
	void returnsTheThreeMostRecentHolidaysNewestFirst() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(NL_2026);

		assertThat(serviceOn("2026-12-21").getLastCelebratedHolidays(NL)).containsExactly(
				celebrated("2026-05-25", "Whit Monday"),
				celebrated("2026-05-24", "Pentecost"),
				celebrated("2026-05-14", "Ascension Day"));
	}

	@Test
	void excludesAHolidayDatedToday() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(NL_2026);

		assertThat(serviceOn("2026-05-25").getLastCelebratedHolidays(NL)).containsExactly(
				celebrated("2026-05-24", "Pentecost"),
				celebrated("2026-05-14", "Ascension Day"),
				celebrated("2026-04-27", "King's Day"));
	}

	@Test
	void excludesFutureAndRegionalHolidays() {
		when(nagerClient.getPublicHolidays(2026, "DE")).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				holiday("2026-04-03", "Good Friday"),
				holiday("2026-04-06", "Easter Monday"),
				regional("2026-06-04", "Corpus Christi"),
				holiday("2026-10-03", "German Unity Day"),
				regional("2026-11-01", "All Saints' Day"),
				holiday("2026-12-25", "Christmas Day")));

		assertThat(serviceOn("2026-12-21").getLastCelebratedHolidays("DE")).containsExactly(
				celebrated("2026-10-03", "German Unity Day"),
				celebrated("2026-04-06", "Easter Monday"),
				celebrated("2026-04-03", "Good Friday"));
	}

	@Test
	void completesFromThePreviousYearWhenFewerThanThreeHavePassed() {
		when(nagerClient.getPublicHolidays(2027, NL)).thenReturn(NL_2027);
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(NL_2026);

		assertThat(serviceOn("2027-01-05").getLastCelebratedHolidays(NL)).containsExactly(
				celebrated("2027-01-01", "New Year's Day"),
				celebrated("2026-12-26", "St. Stephen's Day"),
				celebrated("2026-12-25", "Christmas Day"));
	}

	@Test
	void takesAllThreeFromThePreviousYearOnJanuaryFirst() {
		when(nagerClient.getPublicHolidays(2027, NL)).thenReturn(NL_2027);
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(NL_2026);

		assertThat(serviceOn("2027-01-01").getLastCelebratedHolidays(NL)).containsExactly(
				celebrated("2026-12-26", "St. Stephen's Day"),
				celebrated("2026-12-25", "Christmas Day"),
				celebrated("2026-05-25", "Whit Monday"));
	}

	@Test
	void doesNotFetchThePreviousYearWhenThreeHavePassed() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(NL_2026);

		serviceOn("2026-12-21").getLastCelebratedHolidays(NL);

		verify(nagerClient).getPublicHolidays(2026, NL);
		verifyNoMoreInteractions(nagerClient);
	}

	@Test
	void returnsFewerThanThreeWhenTheDataHasFewer() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(holiday("2026-01-01", "New Year's Day")));
		when(nagerClient.getPublicHolidays(2025, NL)).thenReturn(List.of(holiday("2025-12-25", "Christmas Day")));

		assertThat(serviceOn("2026-12-21").getLastCelebratedHolidays(NL)).containsExactly(
				celebrated("2026-01-01", "New Year's Day"),
				celebrated("2025-12-25", "Christmas Day"));
	}

	private HolidayService serviceOn(String today) {
		Clock clock = Clock.fixed(LocalDate.parse(today).atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
		return new HolidayService(nagerClient, clock);
	}

	private static NagerHoliday holiday(String date, String name) {
		return new NagerHoliday(LocalDate.parse(date), "Local " + name, name, true, List.of("Public"));
	}

	private static NagerHoliday regional(String date, String name) {
		return new NagerHoliday(LocalDate.parse(date), "Local " + name, name, false, List.of("Public"));
	}

	private static CelebratedHoliday celebrated(String date, String name) {
		return new CelebratedHoliday(LocalDate.parse(date), name);
	}

}
