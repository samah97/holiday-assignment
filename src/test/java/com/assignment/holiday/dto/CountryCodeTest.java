package com.assignment.holiday.dto;

import com.assignment.holiday.exception.InvalidCountryCodeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CountryCodeTest {

	@ParameterizedTest
	@ValueSource(strings = { "NL", "nl", "Nl", "nL" })
	void normalizesToUpperCase(String value) {
		assertThat(new CountryCode(value).value()).isEqualTo("NL");
	}

	@Test
	void isEqualToTheSameCodeInAnotherCase() {
		assertThat(new CountryCode("nl")).isEqualTo(new CountryCode("NL")).hasSameHashCodeAs(new CountryCode("NL"));
	}

	@Test
	void printsAsItsCode() {
		assertThat(new CountryCode("nl")).hasToString("NL");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "N", "NLD", "N1", "N ", "ß", "ÄÖ" })
	void rejectsAValueThatIsNotTwoLetters(String value) {
		assertThatThrownBy(() -> new CountryCode(value)).isInstanceOf(InvalidCountryCodeException.class)
			.hasMessage("must be 2 letters (ISO 3166-1 alpha-2)");
	}

}
