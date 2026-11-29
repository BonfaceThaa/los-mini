package com.credvenn.lm.applicationvariable;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.credvenn.lm.common.exception.BadRequestException;
import com.credvenn.lm.origination.*;
import com.credvenn.lm.scoring.ScorecardDtos;
import com.credvenn.lm.tenant.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;

class ConditionalQuestionValidationTest {
    @Test void requiredChildOnlyAppliesWhenParentMatches() throws Exception {
        var definitions = mock(ApplicationVariableDefinitionRepository.class);
        var json = new ObjectMapper();
        var service = new ApplicationVariableService(definitions, mock(ApplicationVariableRepository.class), json,
                mock(OriginationProfileRepository.class), mock(OriginationProfileResolver.class), mock(OriginationProfileValidator.class), mock(TenantRepository.class));
        var parent = new ApplicationVariableDefinition(); parent.setCode("LOANS"); parent.setRequired(true);
        parent.setFieldType(ApplicationVariableFieldType.SINGLE_SELECT); parent.setOptionsJson("[{\"value\":\"YES\",\"label\":\"Yes\"},{\"value\":\"NO\",\"label\":\"No\"}]");
        org.springframework.test.util.ReflectionTestUtils.setField(parent, "id", "q4");
        var child = new ApplicationVariableDefinition(); child.setCode("TYPES"); child.setRequired(true);
        child.setFieldType(ApplicationVariableFieldType.MULTI_SELECT); child.setOptionsJson("[{\"value\":\"BANK\",\"label\":\"Bank\"}]");
        org.springframework.test.util.ReflectionTestUtils.setField(child, "id", "q5");
        when(definitions.findApplicableForCreation("tenant", "profile")).thenReturn(List.of(parent, child));
        var draft = new ScorecardDtos.Draft(null, null, List.of(new ScorecardDtos.QuestionRule("q5", new ScorecardDtos.Condition("LOANS", Set.of("YES")))));
        String snapshot = json.writeValueAsString(new ScorecardDtos.Snapshot(draft, List.of()));
        var no = new ApplicationVariableDtos.AnswerRequest("q4", null, List.of("NO"));
        var yes = new ApplicationVariableDtos.AnswerRequest("q4", null, List.of("YES"));
        assertEquals(1, service.prepareWithScorecard("tenant", "profile", List.of(no), snapshot).size());
        assertThrows(BadRequestException.class, () -> service.prepareWithScorecard("tenant", "profile", List.of(yes), snapshot));
    }

    @Test void validatesAgainstPublishedVersionAfterQuestionWasEditedOrDeactivated() throws Exception {
        var definitions = mock(ApplicationVariableDefinitionRepository.class);
        var json = new ObjectMapper();
        var service = new ApplicationVariableService(definitions, mock(ApplicationVariableRepository.class), json,
                mock(OriginationProfileRepository.class), mock(OriginationProfileResolver.class), mock(OriginationProfileValidator.class), mock(TenantRepository.class));
        when(definitions.findApplicableForCreation("tenant", "profile")).thenReturn(List.of());
        var original = new ApplicationVariableDtos.DefinitionResponse("q1", "INCOME", "Income?", null,
                ApplicationVariableFieldType.SINGLE_SELECT, true, true, 0, 1, null, null,
                List.of(new ApplicationVariableDtos.Option("SALARY", "Salary")), "profile", java.math.BigDecimal.TEN);
        var draft = new ScorecardDtos.Draft(null, null, List.of(new ScorecardDtos.QuestionRule("q1", null)));
        var request = new ApplicationVariableDtos.AnswerRequest("q1", null, List.of("SALARY"));
        var result = service.prepareWithScorecard("tenant", "profile", List.of(request), json.writeValueAsString(new ScorecardDtos.Snapshot(draft, List.of(original))));
        assertEquals(1, result.get(0).definitionVersion());
        assertEquals("SALARY", result.get(0).snapshot().selectedValues().get(0).value());
    }

    @Test void listReturnsPublishedQuestionAndCondition() throws Exception {
        var definitions = mock(ApplicationVariableDefinitionRepository.class);
        var resolver = mock(OriginationProfileResolver.class);
        var json = new ObjectMapper();
        var service = new ApplicationVariableService(definitions, mock(ApplicationVariableRepository.class), json,
                mock(OriginationProfileRepository.class), resolver, mock(OriginationProfileValidator.class), mock(TenantRepository.class));
        when(resolver.resolveForApplication("tenant", "PHONE")).thenReturn("profile");
        when(definitions.findApplicableForCreation("tenant", "profile")).thenReturn(List.of());
        var published = new ApplicationVariableDtos.DefinitionResponse("q5", "TYPES", "Types?", null,
                ApplicationVariableFieldType.MULTI_SELECT, true, true, 0, 1, null, null,
                List.of(new ApplicationVariableDtos.Option("BANK", "Bank")), "profile", java.math.BigDecimal.TEN);
        var condition = new ScorecardDtos.Condition("LOANS", Set.of("YES"));
        var draft = new ScorecardDtos.Draft(null, null, List.of(new ScorecardDtos.QuestionRule("q5", condition)));
        when(definitions.findActiveScorecardSnapshot("tenant", "profile")).thenReturn(Optional.of(json.writeValueAsString(new ScorecardDtos.Snapshot(draft, List.of(published)))));
        var result = service.list("tenant", true, "PHONE");
        assertEquals("q5", result.get(0).id());
        assertEquals(condition, result.get(0).applicabilityCondition());
    }
}
