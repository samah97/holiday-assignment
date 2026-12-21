package com.assignment.holiday.exception;

public class UnknownCountryException extends RuntimeException {

	public UnknownCountryException(String countryCode) {
		super("Unknown country code: " + countryCode);
	}

}
