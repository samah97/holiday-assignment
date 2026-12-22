package com.assignment.holiday.exception;

import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler
	ProblemDetail handleUnknownCountry(UnknownCountryException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handleUnsupportedYear(UnsupportedYearException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler
	ProblemDetail handleProviderTimeout(HolidayProviderTimeoutException ex) {
		return providerFailure(HttpStatus.GATEWAY_TIMEOUT, ex);
	}

	@ExceptionHandler
	ProblemDetail handleProviderFailure(HolidayProviderException ex) {
		return providerFailure(HttpStatus.BAD_GATEWAY, ex);
	}

	@Override
	protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		String detail = ex.getParameterValidationResults()
			.stream()
			.flatMap(result -> result.getResolvableErrors()
				.stream()
				.map(error -> result.getMethodParameter().getParameterName() + " " + error.getDefaultMessage()))
			.distinct()
			.collect(Collectors.joining("; "));
		ProblemDetail body = createProblemDetail(ex, status, detail, null, null, request);
		return handleExceptionInternal(ex, body, headers, status, request);
	}

	@Override
	protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		if (ex.getMostSpecificCause() instanceof InvalidCountryCodeException invalid) {
			ProblemDetail body = createProblemDetail(ex, status, ex.getPropertyName() + " " + invalid.getMessage(), null,
					null, request);
			return handleExceptionInternal(ex, body, headers, status, request);
		}
		return super.handleTypeMismatch(ex, headers, status, request);
	}

	private static ProblemDetail providerFailure(HttpStatus status, HolidayProviderException ex) {
		log.warn("{} ({})", ex.getMessage(), status, ex);
		return ProblemDetail.forStatusAndDetail(status, ex.getMessage());
	}

}
