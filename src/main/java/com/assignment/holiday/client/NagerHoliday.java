package com.assignment.holiday.client;

import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record NagerHoliday(LocalDate date, String localName, String name, boolean global, List<String> types) {

	public NagerHoliday {
		types = (types != null) ? List.copyOf(types) : List.of();
	}

}
