package com.credvenn.lm.application;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.Validation;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ApplicationRequestValidationTest {
    private final jakarta.validation.Validator validator = Validation.byDefaultProvider().configure()
            .clockProvider(() -> Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC))
            .buildValidatorFactory().getValidator();

    private boolean invalid(String field, LocalDate dob, String gender) {
        var request = new ApplicationDtos.CreateLoanRequestApplicationRequest("Mary", null, "Test", "0700000000",
                "12345678", ApplicantIdType.values()[0], dob, gender, null, BigDecimal.ONE, 12);
        return validator.validate(request).stream().anyMatch(v -> v.getPropertyPath().toString().equals(field));
    }

    @Test
    void validatesAgeAndRequiredDate() {
        assertFalse(invalid("dob", LocalDate.of(2008, 12, 14), null));
        assertTrue(invalid("dob", LocalDate.of(2008, 12, 15), null));
        assertTrue(invalid("dob", null, null));
        assertTrue(invalid("dob", LocalDate.of(2027, 1, 1), null));
    }

    @Test
    void validatesOptionalGenderIgnoringCase() {
        var dob = LocalDate.of(1990, 1, 1);
        for (String gender : new String[] {"MALE", "Female", "OTHER", "PREFER_NOT_TO_SAY", null}) {
            assertFalse(invalid("gender", dob, gender));
        }
        assertTrue(invalid("gender", dob, "unknown"));
        assertTrue(invalid("gender", dob, ""));
    }
}
