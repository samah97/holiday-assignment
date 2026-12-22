package com.assignment.holiday.exception;

public class InvalidCountryCodeException extends IllegalArgumentException {

	public InvalidCountryCodeException() {
		super("must be 2 letters (ISO 3166-1 alpha-2)");
	}

}
