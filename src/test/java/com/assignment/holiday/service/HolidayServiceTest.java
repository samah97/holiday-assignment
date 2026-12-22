package com.assignment.holiday.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import com.assignment.holiday.client.NagerClient;
import com.assignment.holiday.client.NagerHoliday;
import com.assignment.holiday.dto.CelebratedHoliday;
import com.assignment.holiday.dto.WeekdayHolidayCount;
import com.assignment.holiday.exception.UnknownCountryException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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

	@Test
	void countsOnlyHolidaysFromMondayToFriday() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				holiday("2026-04-05", "Easter Sunday"),
				holiday("2026-04-06", "Easter Monday"),
				holiday("2026-12-25", "Christmas Day"),
				holiday("2026-12-26", "St. Stephen's Day")));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of(NL))).containsExactly(count(NL, 3));
	}

	@Test
	void countsOnlyNationwideHolidays() {
		when(nagerClient.getPublicHolidays(2026, "DE")).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				regional("2026-06-04", "Corpus Christi"),
				holiday("2026-12-25", "Christmas Day")));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of("DE"))).containsExactly(count("DE", 2));
	}

	@Test
	void countsOnlyHolidaysOfThePublicType() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				typed("2026-04-03", "Good Friday", "School", "Authorities", "Observance"),
				typed("2026-05-05", "Liberation Day", "School", "Authorities"),
				typed("2026-12-25", "Christmas Day", "Bank", "Public")));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of(NL))).containsExactly(count(NL, 2));
	}

	@Test
	void countsTwoHolidaysOnOneDateOnce() {
		when(nagerClient.getPublicHolidays(2026, "ES")).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				holiday("2026-01-06", "Epiphany"),
				holiday("2026-01-06", "Three Kings' Day")));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of("ES"))).containsExactly(count("ES", 2));
	}

	@Test
	void sortsByCountDescending() {
		when(nagerClient.getPublicHolidays(2026, "DE")).thenReturn(weekdayHolidays(2));
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(3));
		when(nagerClient.getPublicHolidays(2026, "BE")).thenReturn(weekdayHolidays(1));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of("DE", NL, "BE"))).containsExactly(
				count(NL, 3), count("DE", 2), count("BE", 1));
	}

	@Test
	void sortsTiesByCountryCode() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(2));
		when(nagerClient.getPublicHolidays(2026, "DE")).thenReturn(weekdayHolidays(1));
		when(nagerClient.getPublicHolidays(2026, "BE")).thenReturn(weekdayHolidays(2));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of(NL, "DE", "BE"))).containsExactly(
				count("BE", 2), count(NL, 2), count("DE", 1));
	}

	@Test
	void countsADuplicateCountryCodeOnce() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(3));

		assertThat(service().getWeekdayHolidayCounts(2026, List.of(NL, NL))).containsExactly(count(NL, 3));
		verify(nagerClient).getPublicHolidays(2026, NL);
	}

	@Test
	void failsWithTheExceptionOfAFailedFetch() {
		UnknownCountryException failure = new UnknownCountryException("XX");
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(3));
		when(nagerClient.getPublicHolidays(2026, "XX")).thenThrow(failure);

		assertThatThrownBy(() -> service().getWeekdayHolidayCounts(2026, List.of(NL, "XX"))).isSameAs(failure);
	}

	@Test
	void fetchesTheCountriesInParallel() {
		CountDownLatch allFetching = new CountDownLatch(2);
		when(nagerClient.getPublicHolidays(eq(2026), anyString())).thenAnswer(invocation -> {
			allFetching.countDown();
			if (!allFetching.await(5, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Countries were fetched one after another");
			}
			return weekdayHolidays(1);
		});

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(service(executor).getWeekdayHolidayCounts(2026, List.of(NL, "BE")))
				.containsExactlyInAnyOrder(count(NL, 1), count("BE", 1));
		}
	}

	@Test
	void fetchesOnTheGivenExecutor() {
		AtomicInteger tasks = new AtomicInteger();
		when(nagerClient.getPublicHolidays(eq(2026), anyString())).thenReturn(weekdayHolidays(1));

		service(task -> {
			tasks.incrementAndGet();
			task.run();
		}).getWeekdayHolidayCounts(2026, List.of(NL, "BE"));

		assertThat(tasks).hasValue(2);
	}

	private HolidayService service() {
		return service(Runnable::run);
	}

	private HolidayService service(Executor executor) {
		return new HolidayService(nagerClient, clockOn("2026-12-21"), executor);
	}

	private HolidayService serviceOn(String today) {
		return new HolidayService(nagerClient, clockOn(today), Runnable::run);
	}

	private static Clock clockOn(String today) {
		return Clock.fixed(LocalDate.parse(today).atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
	}

	private static NagerHoliday holiday(String date, String name) {
		return new NagerHoliday(LocalDate.parse(date), "Local " + name, name, true, List.of("Public"));
	}

	private static NagerHoliday regional(String date, String name) {
		return new NagerHoliday(LocalDate.parse(date), "Local " + name, name, false, List.of("Public"));
	}

	private static NagerHoliday typed(String date, String name, String... types) {
		return new NagerHoliday(LocalDate.parse(date), "Local " + name, name, true, List.of(types));
	}

	private static List<NagerHoliday> weekdayHolidays(int count) {
		return Stream.of(
				holiday("2026-01-01", "New Year's Day"),
				holiday("2026-04-06", "Easter Monday"),
				holiday("2026-12-25", "Christmas Day"))
			.limit(count)
			.toList();
	}

	private static CelebratedHoliday celebrated(String date, String name) {
		return new CelebratedHoliday(LocalDate.parse(date), name);
	}

	private static WeekdayHolidayCount count(String countryCode, int weekdayHolidays) {
		return new WeekdayHolidayCount(countryCode, weekdayHolidays);
	}

}
