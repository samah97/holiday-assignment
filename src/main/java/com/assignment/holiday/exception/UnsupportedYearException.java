package com.assignment.holiday.exception;

public class UnsupportedYearException extends RuntimeException {

	public UnsupportedYearException(int year) {
		super("Year " + year + " is not supported");
	}

}
