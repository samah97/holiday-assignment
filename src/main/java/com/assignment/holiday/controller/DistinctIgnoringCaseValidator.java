package com.assignment.holiday.controller;

import java.util.Collection;
import java.util.Locale;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class DistinctIgnoringCaseValidator implements ConstraintValidator<DistinctIgnoringCase, Collection<String>> {

	@Override
	public boolean isValid(Collection<String> values, ConstraintValidatorContext context) {
		return values == null
				|| values.stream().map(value -> value.toUpperCase(Locale.ROOT)).distinct().count() == values.size();
	}

}
