package com.credvenn.lm.application;

import com.credvenn.lm.common.exception.BadRequestException;
import java.util.Locale;

/** Classifies a search term before choosing the appropriate database query. */
record ApplicationSearchTerm(Type type, String value) {
    enum Type { PHONE, NATIONAL_ID, NAME }

    static ApplicationSearchTerm parse(String input) {
        if (input == null || input.isBlank()) {
            throw new BadRequestException("Search term is required");
        }
        String value = input.strip();
        if (value.matches("254[0-9]{9}")) {
            return new ApplicationSearchTerm(Type.PHONE, value);
        }
        if (value.matches("[0-9]{6}")) {
            return new ApplicationSearchTerm(Type.NATIONAL_ID, value);
        }
        if (value.length() >= 2 && value.length() <= 100
                && value.matches("[\\p{L}\\p{M} '’-]+")
                && value.codePoints().anyMatch(Character::isLetter)) {
            return new ApplicationSearchTerm(Type.NAME, value);
        }
        throw new BadRequestException("Enter a name, a 12-digit phone starting with 254, or a 6-digit ID");
    }

    String namePrefix() {
        return value.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
