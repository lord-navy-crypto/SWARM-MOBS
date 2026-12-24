package dev.swarmmobs.algorithm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SwarmPerformanceGovernorPolicyTest {
    private static SwarmPerformanceGovernorPolicy.Sample normal() {
        return new SwarmPerformanceGovernorPolicy.Sample(28.0, 1.5, 20, 0.05);
    }

    @Test
    void requiresSustainedPressureBeforeConstrainingOptionalWork() {
        var governor = new SwarmPerformanceGovernorPolicy();
        var pressure = new SwarmPerformanceGovernorPolicy.Sample(43.0, 2.0, 30, 0.1);

        for (int i = 0; i < 4; i++) {
            assertEquals(SwarmPerformanceGovernorPolicy.Mode.NORMAL,
                    governor.update(pressure).mode());
        }
        var decision = governor.update(pressure);
        assertEquals(SwarmPerformanceGovernorPolicy.Mode.CONSTRAINED, decision.mode());
        assertEquals(0.65, decision.optionalWorkScale());
        assertFalse(decision.visualizationEnabled());
        assertTrue(decision.learningEnabled());
    }

    @Test
    void criticalPressureEscalatesQuicklyAndDisablesOptionalLearning() {
        var governor = new SwarmPerformanceGovernorPolicy();
        var pressure = new SwarmPerformanceGovernorPolicy.Sample(50.0, 12.0, 80, 0.8);

        governor.update(pressure);
        governor.update(pressure);
        var decision = governor.update(pressure);

        assertEquals(SwarmPerformanceGovernorPolicy.Mode.CRITICAL, decision.mode());
        assertEquals(0.25, decision.optionalWorkScale());
        assertFalse(decision.learningEnabled());
        assertFalse(decision.visualizationEnabled());
        assertEquals("server tick P95 pressure", decision.reason());
    }

    @Test
    void recoveryUsesLongHysteresisToAvoidModeOscillation() {
        var governor = new SwarmPerformanceGovernorPolicy();
        var pressure = new SwarmPerformanceGovernorPolicy.Sample(43.0, 2.0, 30, 0.1);
        for (int i = 0; i < 5; i++) governor.update(pressure);

        for (int i = 0; i < 99; i++) {
            assertNotEquals(SwarmPerformanceGovernorPolicy.Mode.NORMAL,
                    governor.update(normal()).mode());
        }
        assertEquals(SwarmPerformanceGovernorPolicy.Mode.NORMAL,
                governor.update(normal()).mode());
    }

    @Test
    void rejectsInvalidMeasurements() {
        assertThrows(IllegalArgumentException.class,
                () -> new SwarmPerformanceGovernorPolicy.Sample(Double.NaN, 1, 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new SwarmPerformanceGovernorPolicy.Sample(1, 1, 1, 1.1));
    }

    @Test
    void resetRestoresBaselineModeAndCounters() {
        var governor = new SwarmPerformanceGovernorPolicy();
        var pressure = new SwarmPerformanceGovernorPolicy.Sample(43.0, 2.0, 30, 0.1);
        for (int i = 0; i < 5; i++) governor.update(pressure);
        governor.reset();

        assertEquals(SwarmPerformanceGovernorPolicy.Mode.NORMAL, governor.mode());
        assertEquals(SwarmPerformanceGovernorPolicy.Mode.NORMAL,
                governor.update(normal()).mode());
    }
}
