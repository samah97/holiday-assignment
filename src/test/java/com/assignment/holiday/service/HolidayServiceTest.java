package com.assignment.holiday.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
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
import com.assignment.holiday.dto.CountryCode;
import com.assignment.holiday.dto.SharedHoliday;
import com.assignment.holiday.dto.WeekdayHolidayCount;
import com.assignment.holiday.exception.UnknownCountryException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HolidayServiceTest {

	private static final CountryCode NL = new CountryCode("NL");

	private static final CountryCode BE = new CountryCode("BE");

	private static final CountryCode DE = new CountryCode("DE");

	private static final CountryCode ES = new CountryCode("ES");

	private static final CountryCode AT = new CountryCode("AT");

	private static final CountryCode XX = new CountryCode("XX");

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
		when(nagerClient.getPublicHolidays(2026, DE)).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				holiday("2026-04-03", "Good Friday"),
				holiday("2026-04-06", "Easter Monday"),
				regional("2026-06-04", "Corpus Christi"),
				holiday("2026-10-03", "German Unity Day"),
				regional("2026-11-01", "All Saints' Day"),
				holiday("2026-12-25", "Christmas Day")));

		assertThat(serviceOn("2026-12-21").getLastCelebratedHolidays(DE)).containsExactly(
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

		assertThat(service().getWeekdayHolidayCounts(2026, codes(NL))).containsExactly(count(NL, 3));
	}

	@Test
	void countsOnlyNationwideHolidays() {
		when(nagerClient.getPublicHolidays(2026, DE)).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				regional("2026-06-04", "Corpus Christi"),
				holiday("2026-12-25", "Christmas Day")));

		assertThat(service().getWeekdayHolidayCounts(2026, codes(DE))).containsExactly(count(DE, 2));
	}

	@Test
	void countsOnlyHolidaysOfThePublicType() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				typed("2026-04-03", "Good Friday", "School", "Authorities", "Observance"),
				typed("2026-05-05", "Liberation Day", "School", "Authorities"),
				typed("2026-12-25", "Christmas Day", "Bank", "Public")));

		assertThat(service().getWeekdayHolidayCounts(2026, codes(NL))).containsExactly(count(NL, 2));
	}

	@Test
	void countsTwoHolidaysOnOneDateOnce() {
		when(nagerClient.getPublicHolidays(2026, ES)).thenReturn(List.of(
				holiday("2026-01-01", "New Year's Day"),
				holiday("2026-01-06", "Epiphany"),
				holiday("2026-01-06", "Three Kings' Day")));

		assertThat(service().getWeekdayHolidayCounts(2026, codes(ES))).containsExactly(count(ES, 2));
	}

	@Test
	void sortsByCountDescending() {
		when(nagerClient.getPublicHolidays(2026, DE)).thenReturn(weekdayHolidays(2));
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(3));
		when(nagerClient.getPublicHolidays(2026, BE)).thenReturn(weekdayHolidays(1));

		assertThat(service().getWeekdayHolidayCounts(2026, codes(DE, NL, BE))).containsExactly(
				count(NL, 3), count(DE, 2), count(BE, 1));
	}

	@Test
	void sortsTiesByCountryCode() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(2));
		when(nagerClient.getPublicHolidays(2026, DE)).thenReturn(weekdayHolidays(1));
		when(nagerClient.getPublicHolidays(2026, BE)).thenReturn(weekdayHolidays(2));

		assertThat(service().getWeekdayHolidayCounts(2026, codes(NL, DE, BE))).containsExactly(
				count(BE, 2), count(NL, 2), count(DE, 1));
	}

	@Test
	void failsWithTheExceptionOfAFailedFetch() {
		UnknownCountryException failure = new UnknownCountryException(XX.value());
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(weekdayHolidays(3));
		when(nagerClient.getPublicHolidays(2026, XX)).thenThrow(failure);

		assertThatThrownBy(() -> service().getWeekdayHolidayCounts(2026, codes(NL, XX))).isSameAs(failure);
	}

	@Test
	void fetchesTheCountriesInParallel() {
		stubFetchesThatWaitForEachOther(2);

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(service(executor).getWeekdayHolidayCounts(2026, codes(NL, BE)))
				.containsExactlyInAnyOrder(count(NL, 1), count(BE, 1));
		}
	}

	@Test
	void fetchesOnTheGivenExecutor() {
		AtomicInteger tasks = new AtomicInteger();
		when(nagerClient.getPublicHolidays(eq(2026), any())).thenReturn(weekdayHolidays(1));

		service(task -> {
			tasks.incrementAndGet();
			task.run();
		}).getWeekdayHolidayCounts(2026, codes(NL, BE));

		assertThat(tasks).hasValue(2);
	}

	@Test
	void returnsOnlyTheDatesBothCountriesCelebrate() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(
				local("2026-01-01", "Nieuwjaarsdag"),
				local("2026-04-27", "Koningsdag"),
				local("2026-12-25", "Eerste Kerstdag")));
		when(nagerClient.getPublicHolidays(2026, BE)).thenReturn(List.of(
				local("2026-01-01", "Nieuwjaar"),
				local("2026-07-21", "Nationale feestdag"),
				local("2026-12-25", "Kerstdag")));

		assertThat(service().getSharedHolidays(2026, NL, BE)).containsExactly(
				shared("2026-01-01", Map.of("NL", List.of("Nieuwjaarsdag"), "BE", List.of("Nieuwjaar"))),
				shared("2026-12-25", Map.of("NL", List.of("Eerste Kerstdag"), "BE", List.of("Kerstdag"))));
	}

	@Test
	void excludesRegionalHolidaysFromSharedDates() {
		when(nagerClient.getPublicHolidays(2026, DE)).thenReturn(List.of(
				local("2026-01-01", "Neujahr"),
				regional("2026-01-06", "Heilige Drei Könige")));
		when(nagerClient.getPublicHolidays(2026, AT)).thenReturn(List.of(
				local("2026-01-01", "Neujahr"),
				local("2026-01-06", "Heilige Drei Könige")));

		assertThat(service().getSharedHolidays(2026, DE, AT)).extracting(SharedHoliday::date)
			.containsExactly(date("2026-01-01"));
	}

	@Test
	void listsADateWithSeveralHolidaysOnceWithAllTheirLocalNames() {
		when(nagerClient.getPublicHolidays(2026, ES)).thenReturn(List.of(
				local("2026-01-06", "Epifanía del Señor"),
				local("2026-01-06", "Día de Reyes"),
				local("2026-01-06", "Epifanía del Señor")));
		when(nagerClient.getPublicHolidays(2026, AT)).thenReturn(List.of(local("2026-01-06", "Heilige Drei Könige")));

		assertThat(service().getSharedHolidays(2026, ES, AT)).containsExactly(shared("2026-01-06",
				Map.of("ES", List.of("Epifanía del Señor", "Día de Reyes"), "AT", List.of("Heilige Drei Könige"))));
	}

	@Test
	void sortsSharedDatesAscending() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(
				local("2026-12-25", "Eerste Kerstdag"),
				local("2026-05-14", "Hemelvaartsdag"),
				local("2026-04-06", "Tweede Paasdag"),
				local("2026-01-01", "Nieuwjaarsdag")));
		when(nagerClient.getPublicHolidays(2026, BE)).thenReturn(List.of(
				local("2026-05-14", "Onze Lieve Heer hemel"),
				local("2026-01-01", "Nieuwjaar"),
				local("2026-12-25", "Kerstdag"),
				local("2026-04-06", "Paasmaandag")));

		assertThat(service().getSharedHolidays(2026, NL, BE)).extracting(SharedHoliday::date)
			.containsExactly(date("2026-01-01"), date("2026-04-06"), date("2026-05-14"), date("2026-12-25"));
	}

	@Test
	void returnsNoSharedHolidaysWhenNoDateIsShared() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(local("2026-04-27", "Koningsdag")));
		when(nagerClient.getPublicHolidays(2026, BE)).thenReturn(List.of(local("2026-07-21", "Nationale feestdag")));

		assertThat(service().getSharedHolidays(2026, NL, BE)).isEmpty();
	}

	@Test
	void keysTheLocalNamesInRequestOrder() {
		when(nagerClient.getPublicHolidays(2026, NL)).thenReturn(List.of(local("2026-01-01", "Nieuwjaarsdag")));
		when(nagerClient.getPublicHolidays(2026, BE)).thenReturn(List.of(local("2026-01-01", "Nieuwjaar")));

		assertThat(service().getSharedHolidays(2026, NL, BE).getFirst().localNames().keySet())
			.containsExactly("NL", "BE");
		assertThat(service().getSharedHolidays(2026, BE, NL).getFirst().localNames().keySet())
			.containsExactly("BE", "NL");
	}

	@Test
	void fetchesBothCountriesOfSharedHolidaysInParallel() {
		stubFetchesThatWaitForEachOther(2);

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			assertThat(service(executor).getSharedHolidays(2026, NL, BE)).hasSize(1);
		}
	}

	private void stubFetchesThatWaitForEachOther(int countries) {
		CountDownLatch allFetching = new CountDownLatch(countries);
		when(nagerClient.getPublicHolidays(eq(2026), any())).thenAnswer(invocation -> {
			allFetching.countDown();
			if (!allFetching.await(5, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Countries were fetched one after another");
			}
			return weekdayHolidays(1);
		});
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

	private static NagerHoliday local(String date, String localName) {
		return new NagerHoliday(LocalDate.parse(date), localName, "English " + localName, true, List.of("Public"));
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

	private static SequencedSet<CountryCode> codes(CountryCode... countryCodes) {
		return new LinkedHashSet<>(List.of(countryCodes));
	}

	private static WeekdayHolidayCount count(CountryCode countryCode, int weekdayHolidays) {
		return new WeekdayHolidayCount(countryCode.value(), weekdayHolidays);
	}

	private static SharedHoliday shared(String date, Map<String, List<String>> localNames) {
		return new SharedHoliday(LocalDate.parse(date), localNames);
	}

	private static LocalDate date(String date) {
		return LocalDate.parse(date);
	}

}
