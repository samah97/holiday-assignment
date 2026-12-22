package com.assignment.holiday.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedCollection;
import java.util.SequencedSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.assignment.holiday.client.NagerClient;
import com.assignment.holiday.client.NagerHoliday;
import com.assignment.holiday.dto.CelebratedHoliday;
import com.assignment.holiday.dto.CountryCode;
import com.assignment.holiday.dto.SharedHoliday;
import com.assignment.holiday.dto.WeekdayHolidayCount;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.stereotype.Service;

@Service
public class HolidayService {

	private static final int LAST_CELEBRATED_COUNT = 3;

	private static final String PUBLIC_TYPE = "Public";

	private static final Set<DayOfWeek> WEEKEND = EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

	private static final Comparator<WeekdayHolidayCount> MOST_WEEKDAY_HOLIDAYS_FIRST = Comparator
		.comparingInt(WeekdayHolidayCount::weekdayHolidays)
		.reversed()
		.thenComparing(WeekdayHolidayCount::countryCode);

	private final NagerClient nagerClient;

	private final Clock clock;

	private final Executor executor;

	public HolidayService(NagerClient nagerClient, Clock clock,
			@Qualifier(TaskExecutionAutoConfiguration.APPLICATION_TASK_EXECUTOR_BEAN_NAME) Executor executor) {
		this.nagerClient = nagerClient;
		this.clock = clock;
		this.executor = executor;
	}

	public List<CelebratedHoliday> getLastCelebratedHolidays(CountryCode countryCode) {
		LocalDate today = LocalDate.now(clock);
		List<CelebratedHoliday> thisYear = celebratedBefore(today, today.getYear(), countryCode, LAST_CELEBRATED_COUNT);
		if (thisYear.size() == LAST_CELEBRATED_COUNT) {
			return thisYear;
		}
		List<CelebratedHoliday> previousYear = celebratedBefore(today, today.getYear() - 1, countryCode,
				LAST_CELEBRATED_COUNT - thisYear.size());
		return Stream.concat(thisYear.stream(), previousYear.stream()).toList();
	}

	private List<CelebratedHoliday> celebratedBefore(LocalDate today, int year, CountryCode countryCode, int limit) {
		return nagerClient.getPublicHolidays(year, countryCode)
			.stream()
			.filter(NagerHoliday::global)
			.filter(holiday -> holiday.date().isBefore(today))
			.sorted(Comparator.comparing(NagerHoliday::date).reversed())
			.limit(limit)
			.map(holiday -> new CelebratedHoliday(holiday.date(), holiday.name()))
			.toList();
	}

	public List<WeekdayHolidayCount> getWeekdayHolidayCounts(int year, SequencedSet<CountryCode> countryCodes) {
		return fetchInParallel(year, countryCodes).entrySet()
			.stream()
			.map(entry -> new WeekdayHolidayCount(entry.getKey().value(),
					countWeekdayPublicHolidays(entry.getValue())))
			.sorted(MOST_WEEKDAY_HOLIDAYS_FIRST)
			.toList();
	}

	private static int countWeekdayPublicHolidays(List<NagerHoliday> holidays) {
		return holidays.stream()
			.filter(NagerHoliday::global)
			.filter(holiday -> holiday.types().contains(PUBLIC_TYPE))
			.map(NagerHoliday::date)
			.filter(date -> !WEEKEND.contains(date.getDayOfWeek()))
			.collect(Collectors.toSet())
			.size();
	}

	public List<SharedHoliday> getSharedHolidays(int year, CountryCode firstCountryCode,
			CountryCode secondCountryCode) {
		Map<CountryCode, List<NagerHoliday>> holidays = fetchInParallel(year,
				List.of(firstCountryCode, secondCountryCode));
		Map<LocalDate, Set<String>> firstLocalNames = localNamesByDate(holidays.get(firstCountryCode));
		Map<LocalDate, Set<String>> secondLocalNames = localNamesByDate(holidays.get(secondCountryCode));
		return firstLocalNames.keySet()
			.stream()
			.filter(secondLocalNames::containsKey)
			.sorted()
			.map(date -> {
				Map<String, List<String>> localNames = new LinkedHashMap<>();
				localNames.put(firstCountryCode.value(), List.copyOf(firstLocalNames.get(date)));
				localNames.put(secondCountryCode.value(), List.copyOf(secondLocalNames.get(date)));
				return new SharedHoliday(date, localNames);
			})
			.toList();
	}

	private static Map<LocalDate, Set<String>> localNamesByDate(List<NagerHoliday> holidays) {
		return holidays.stream()
			.filter(NagerHoliday::global)
			.collect(Collectors.groupingBy(NagerHoliday::date,
					Collectors.mapping(NagerHoliday::localName, Collectors.toCollection(LinkedHashSet::new))));
	}

	private Map<CountryCode, List<NagerHoliday>> fetchInParallel(int year,
			SequencedCollection<CountryCode> countryCodes) {
		Map<CountryCode, CompletableFuture<List<NagerHoliday>>> fetches = new LinkedHashMap<>();
		for (CountryCode countryCode : countryCodes) {
			fetches.computeIfAbsent(countryCode,
					code -> CompletableFuture.supplyAsync(() -> nagerClient.getPublicHolidays(year, code), executor));
		}
		Map<CountryCode, List<NagerHoliday>> holidays = new LinkedHashMap<>();
		fetches.forEach((countryCode, fetch) -> holidays.put(countryCode, join(fetch)));
		return holidays;
	}

	private static <T> T join(CompletableFuture<T> future) {
		try {
			return future.join();
		}
		catch (CompletionException ex) {
			// Throw what a direct call throws: a catch-all exception handler would otherwise match the wrapper.
			if (ex.getCause() instanceof RuntimeException cause) {
				throw cause;
			}
			throw ex;
		}
	}

}
