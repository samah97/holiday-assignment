package com.assignment.holiday.controller;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

@Documented
@Target({ ElementType.FIELD, ElementType.PARAMETER })
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = DistinctIgnoringCaseValidator.class)
public @interface DistinctIgnoringCase {

	String message() default "must not contain duplicates";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
