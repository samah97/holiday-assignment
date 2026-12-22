package com.assignment.holiday.dto;

import java.util.Locale;
import java.util.regex.Pattern;

import com.assignment.holiday.exception.InvalidCountryCodeException;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(type = "string", pattern = CountryCode.FORMAT)
public record CountryCode(String value) {

	static final String FORMAT = "[A-Za-z]{2}";

	private static final Pattern ALPHA_2 = Pattern.compile(FORMAT);

	public CountryCode {
		if (value == null || !ALPHA_2.matcher(value).matches()) {
			throw new InvalidCountryCodeException();
		}
		value = value.toUpperCase(Locale.ROOT);
	}

	@Override
	public String toString() {
		return value;
	}

}
