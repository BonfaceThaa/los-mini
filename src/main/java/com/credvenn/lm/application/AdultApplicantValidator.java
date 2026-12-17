package com.credvenn.lm.application;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.LocalDate;

public class AdultApplicantValidator implements ConstraintValidator<AdultApplicant, LocalDate> {
    @Override
    public boolean isValid(LocalDate dob, ConstraintValidatorContext context) {
        return dob == null || !dob.plusYears(18).isAfter(LocalDate.now(context.getClockProvider().getClock()));
    }
}
