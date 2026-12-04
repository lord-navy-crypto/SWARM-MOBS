package dev.swarmmobs.ai;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SwarmDimensionRotationPolicyTest {

    @Test
    void eligibleDimensionsAreVisitedInStableRoundRobinOrder() {
        List<String> dimensions = List.of(
                "minecraft:overworld",
                "minecraft:the_nether",
                "minecraft:the_end"
        );

        String first = SwarmDimensionRotationPolicy.next(dimensions, null, Function.identity());
        String second = SwarmDimensionRotationPolicy.next(dimensions, first, Function.identity());
        String third = SwarmDimensionRotationPolicy.next(dimensions, second, Function.identity());
        String wrapped = SwarmDimensionRotationPolicy.next(dimensions, third, Function.identity());

        assertEquals("minecraft:overworld", first);
        assertEquals("minecraft:the_nether", second);
        assertEquals("minecraft:the_end", third);
        assertEquals("minecraft:overworld", wrapped);
    }

    @Test
    void removedPreviousDimensionRestartsAtFirstEligibleDimension() {
        List<String> eligible = List.of("minecraft:the_nether", "minecraft:the_end");
        assertEquals(
                "minecraft:the_nether",
                SwarmDimensionRotationPolicy.next(
                        eligible, "minecraft:overworld", Function.identity())
        );
    }

    @Test
    void emptyEligibilitySetReturnsNull() {
        assertNull(SwarmDimensionRotationPolicy.next(
                List.<String>of(), null, Function.identity()));
        assertNull(SwarmDimensionRotationPolicy.next(
                null, null, Function.identity()));
    }
}
