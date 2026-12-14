package com.baize.extraction;

import com.baize.audit.AuditLogService;
import com.baize.common.BizException;
import com.baize.ontology.OntologyKernelService;
import com.baize.security.UserContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExtractionSelectionTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final OntologyKernelService ontology = mock(OntologyKernelService.class);
    private final ExtractionService service = new ExtractionService(jdbc, new ObjectMapper(), null, null,
            ontology, mock(AuditLogService.class), null);
    private final UserContext user = UserContext.builder().userCode("admin").build();
    private final Map<String, Object> code = Map.of("key", "code", "required", true);
    private final Map<String, Object> note = Map.of("name", "note", "label", "备注");
    private final Map<String, Object> first = Map.of("typeCode", "Bus", "fieldSchema", List.of(code, note));

    @BeforeEach
    void loadDraft() {
        Map<String, Object> payload = Map.of(
                "objectTypes", List.of(first, Map.of("typeCode", "Depot", "fieldSchema", List.of(code, note))),
                "simulation", Map.of("simCode", "SIM_BUS"));
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<Map<String, Object>>>any(), eq("draft"), eq("admin")))
                .thenReturn(List.of(Map.of("industryDomain", "TRANSIT", "draftPayload", payload)));
    }

    @Test
    void filtersEachSchemaIndependentlyAndKeepsTheCompleteDraft() {
        service.publishDraft("draft", Map.of("excludedFieldKeysByType",
                Map.of("Bus", List.of("note"), "Depot", List.of("code"))), user);

        verify(ontology).upsertObjectType(argThat(t -> "Bus".equals(t.get("typeCode"))
                && List.of(code).equals(t.get("fieldSchema"))), eq(user));
        verify(ontology).upsertObjectType(argThat(t -> "Depot".equals(t.get("typeCode"))
                && List.of(note).equals(t.get("fieldSchema"))), eq(user));
        assertThat(first.get("fieldSchema")).isEqualTo(List.of(code, note));
        verify(ontology, never()).upsertSimulationStrategy(anyString(), anyMap(), any());
    }

    @Test
    void defaultsToAllFieldsAndNoSimulation() {
        service.publishDraft("draft", user);
        verify(ontology, times(2)).upsertObjectType(argThat(t -> List.of(code, note).equals(t.get("fieldSchema"))), eq(user));
        verify(ontology, never()).upsertSimulationStrategy(anyString(), anyMap(), any());
    }

    @Test
    void simulationCanStillBeSelected() {
        service.publishDraft("draft", Map.of("includeSimulation", true), user);
        verify(ontology).upsertSimulationStrategy(eq("SIM_BUS"), anyMap(), eq(user));
    }

    @Test
    void cannotPublishAnEmptiedSchema() {
        assertThatThrownBy(() -> service.publishDraft("draft", Map.of("excludedFieldKeysByType",
                Map.of("Bus", List.of("code", "note"))), user))
                .isInstanceOf(BizException.class).hasMessageContaining("至少选择一个字段");
        verifyNoInteractions(ontology);
    }
}
