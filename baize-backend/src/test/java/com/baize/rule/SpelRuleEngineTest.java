package com.baize.rule;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SpelRuleEngineTest {

    private SpelRuleEngine engine;

    @BeforeEach
    void setUp() {
        engine = new SpelRuleEngine(null, new ObjectMapper());
    }

    @Test
    void shouldEvaluateBusSocRedlineRule() {
        String spel = "#form.backupVehicleSoc != null && #form.backupVehicleSoc < 60";
        assertTrue(engine.evaluateBoolean(spel, Map.of("form", Map.of("backupVehicleSoc", 52))));
        assertFalse(engine.evaluateBoolean(spel, Map.of("form", Map.of("backupVehicleSoc", 86))));
    }

    @Test
    void shouldEvaluateOaHandoverRule() {
        String spel = "#form.hasShiftConflict == true && (#form.handoverPerson == null || #form.handoverPerson.trim().isEmpty())";
        Map<String, Object> missingHandover = new HashMap<>();
        missingHandover.put("hasShiftConflict", true);
        missingHandover.put("handoverPerson", "   ");
        assertTrue(engine.evaluateBoolean(spel, Map.of("form", missingHandover)));

        Map<String, Object> validHandover = new HashMap<>();
        validHandover.put("hasShiftConflict", true);
        validHandover.put("handoverPerson", "刘副调度");
        assertFalse(engine.evaluateBoolean(spel, Map.of("form", validHandover)));
    }

    @Test
    void shouldEvaluateWaterPressureRule() {
        String spel = "#incident.pressureMpa < 0.28 && #incident.durationMin >= 3";
        assertTrue(engine.evaluateBoolean(spel, Map.of("incident", Map.of("pressureMpa", 0.24, "durationMin", 5))));
        assertFalse(engine.evaluateBoolean(spel, Map.of("incident", Map.of("pressureMpa", 0.35, "durationMin", 5))));
    }

    @Test
    void shouldBlockUnsafeReflectionInjectionInSandbox() {
        String malicious = "T(java.lang.Runtime).getRuntime().exec('calc')";
        SpelRuleEngine.SyntaxCheckResult check = engine.validateSyntax(malicious);
        assertFalse(check.valid());
        assertFalse(engine.evaluateBoolean(malicious, Map.of()));
    }
}
