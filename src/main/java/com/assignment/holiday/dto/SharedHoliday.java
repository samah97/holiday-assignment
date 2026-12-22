package com.assignment.holiday.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public record SharedHoliday(LocalDate date, Map<String, List<String>> localNames) {
}
