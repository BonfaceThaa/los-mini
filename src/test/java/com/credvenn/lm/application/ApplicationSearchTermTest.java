package com.credvenn.lm.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.credvenn.lm.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;

class ApplicationSearchTermTest {
    @Test
    void classifiesValidSearchTerms() {
        assertEquals(ApplicationSearchTerm.Type.PHONE, ApplicationSearchTerm.parse(" 254712345678 ").type());
        assertEquals(ApplicationSearchTerm.Type.NATIONAL_ID, ApplicationSearchTerm.parse("123456").type());
        assertEquals(ApplicationSearchTerm.Type.NAME, ApplicationSearchTerm.parse("O’Connor").type());
        assertEquals("jane%", ApplicationSearchTerm.parse(" Jane ").namePrefix());
    }

    @Test
    void rejectsInvalidOrIncompleteTerms() {
        for (String input : new String[] {"", "12345", "0712345678", "25471234567", "A", "12abc", "%%", "--"}) {
            assertThrows(BadRequestException.class, () -> ApplicationSearchTerm.parse(input));
        }
        assertThrows(BadRequestException.class, () -> ApplicationSearchTerm.parse(null));
    }
}
