package dev.swarmmobs.algorithm;

import dev.swarmmobs.agent.SwarmAgentArchetype;
import dev.swarmmobs.algorithm.SwarmCombatPlanner.Vec2;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwarmFourSpeciesRoutePolicyTest {
    private static final Vec2 SELF = new Vec2(0,0);
    private static final Vec2 WAYPOINT = new Vec2(5,0);
    private static final Vec2 TARGET = new Vec2(18,0);
    private static final Vec2 FORWARD = new Vec2(1,0);

    private static SwarmFourSpeciesRoutePolicy.Options propose(
            SwarmAgentArchetype type, List<Vec2> traffic) {
        return SwarmFourSpeciesRoutePolicy.propose(type, SELF, WAYPOINT,
                TARGET, FORWARD, traffic, 1, true, true);
    }

    @Test void zombieSpiderSkeletonAndCreeperCanAllSelectBetterMinecraftTrafficLane() {
        for (var type : SwarmAgentArchetype.values()) {
            var candidate = propose(type, List.of(WAYPOINT));
            assertTrue(candidate.eligible(), "type=" + type);
            assertEquals(1,candidate.originalOccupancy());
            assertEquals(0,candidate.leftOccupancy());
            assertEquals(0,candidate.rightOccupancy());
            var picked = SwarmFourSpeciesRoutePolicy.choose(candidate,
                    true,true,0,0);
            assertTrue(picked.changed(), "type=" + type);
            assertEquals(new Vec2(5,2.25),picked.destination());
            assertEquals(0,picked.finalOccupancy());
        }
    }

    @Test void neverChangeRouteWhenNoActualCongestionOrInvalidEvidence() {
        assertFalse(propose(SwarmAgentArchetype.FLANKER,List.of(
                new Vec2(-20,20))).eligible());
        assertFalse(SwarmFourSpeciesRoutePolicy.propose(
                SwarmAgentArchetype.ASSAULT, SELF,WAYPOINT,TARGET,FORWARD,
                List.of(WAYPOINT),0.2,true,true).eligible());
        assertFalse(SwarmFourSpeciesRoutePolicy.propose(
                SwarmAgentArchetype.BREACHER, SELF,WAYPOINT,TARGET,FORWARD,
                List.of(WAYPOINT),1,false,true).eligible());
        assertFalse(SwarmFourSpeciesRoutePolicy.propose(
                SwarmAgentArchetype.RANGED_SUPPORT, SELF,WAYPOINT,TARGET,FORWARD,
                List.of(WAYPOINT),1,true,false).eligible());
        assertFalse(SwarmFourSpeciesRoutePolicy.propose(
                SwarmAgentArchetype.FLANKER, SELF,WAYPOINT,TARGET,new Vec2(0,0),
                List.of(WAYPOINT),1,true,true).eligible());
    }

    @Test void preserveVanillaSpeciesCombatAtCloseGameDistances() {
        for (var type : SwarmAgentArchetype.values()) {
            var p = SwarmFourSpeciesRoutePolicy.propose(type,
                    new Vec2(15,0),WAYPOINT,TARGET,FORWARD,
                    List.of(WAYPOINT),1,true,true);
            assertFalse(p.eligible(), "near target "+type);
        }
    }

    @Test void noWorldSquareAvailableMeansNoDetourNoAttackOverride() {
        var options=propose(SwarmAgentArchetype.BREACHER,List.of(WAYPOINT));
        var picked=SwarmFourSpeciesRoutePolicy.choose(
                options,false,false,0,0);
        assertFalse(picked.changed());
        assertEquals(WAYPOINT,picked.destination());
        assertEquals(0,picked.side());
    }

    @Test void chooseClearerWorldVerifiedCandidateAndPreferPriorSideInTie() {
        var leftOnly=SwarmFourSpeciesRoutePolicy.choose(
                propose(SwarmAgentArchetype.FLANKER,List.of(WAYPOINT)),
                true,false,0,1);
        assertEquals(1,leftOnly.side());
        var rightOnly=SwarmFourSpeciesRoutePolicy.choose(
                propose(SwarmAgentArchetype.FLANKER,List.of(WAYPOINT)),
                false,true,0,0);
        assertEquals(-1,rightOnly.side());
        var held=SwarmFourSpeciesRoutePolicy.choose(
                propose(SwarmAgentArchetype.ASSAULT,List.of(WAYPOINT)),
                true,true,-1,0);
        assertEquals(-1,held.side());
    }

    @Test void choicesNeverPreferEqualOrMoreCrowdedPosition() {
        var o=propose(SwarmAgentArchetype.RANGED_SUPPORT,
                List.of(WAYPOINT, new Vec2(5,1)));
        assertEquals(2,o.originalOccupancy());
        assertEquals(1,o.leftOccupancy());
        assertEquals(0,o.rightOccupancy());
        var selected=SwarmFourSpeciesRoutePolicy.choose(o,true,true,0,0);
        assertTrue(selected.changed());
        assertTrue(selected.finalOccupancy() < selected.originalOccupancy());
    }

    @Test void leftAndRightFlankRolesPreferDistinctLanesWhenEquallyClear() {
        var options = propose(SwarmAgentArchetype.ASSAULT, List.of(WAYPOINT));

        var left = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 0, 0,
                dev.swarmmobs.agent.SwarmRole.FLANK_LEFT);
        var right = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 0, 1,
                dev.swarmmobs.agent.SwarmRole.FLANK_RIGHT);

        assertEquals(1, left.side());
        assertEquals(-1, right.side());
        assertEquals(options.left(), left.destination());
        assertEquals(options.right(), right.destination());
    }

    @Test void rolePreferenceYieldsWhenItsLaneIsMuchMoreCrowded() {
        var options = new SwarmFourSpeciesRoutePolicy.Options(
                WAYPOINT, new Vec2(5, 2.25), new Vec2(5, -2.25),
                4, 3, 0, true);

        var choice = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 0, 0,
                dev.swarmmobs.agent.SwarmRole.FLANK_LEFT);

        assertEquals(-1, choice.side());
        assertEquals(options.right(), choice.destination());
        assertEquals(0, choice.finalOccupancy());
    }

    @Test void previousRouteSideSurvivesOnePeerDifference() {
        var options = new SwarmFourSpeciesRoutePolicy.Options(
                WAYPOINT, new Vec2(5, 2.25), new Vec2(5, -2.25),
                3, 1, 2, true);

        var choice = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 1, 1,
                dev.swarmmobs.agent.SwarmRole.FLANK_RIGHT);

        assertEquals(1, choice.side());
        assertEquals(options.left(), choice.destination());
    }

    @Test void rearAndRangedRolesUseStableComplementaryLanePreferences() {
        var options = propose(SwarmAgentArchetype.BREACHER, List.of(WAYPOINT));

        var frontEven = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 0, 0,
                dev.swarmmobs.agent.SwarmRole.CHASER);
        var rearEven = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 0, 0,
                dev.swarmmobs.agent.SwarmRole.REAR_PRESSURE);
        var rangedEven = SwarmFourSpeciesRoutePolicy.choose(
                options, true, true, 0, 0,
                dev.swarmmobs.agent.SwarmRole.RANGED_SUPPORT);

        assertEquals(1, frontEven.side());
        assertEquals(-1, rearEven.side());
        assertEquals(-1, rangedEven.side());
    }

    @Test void nonFinitePeerCoordinatesDoNotInflateTrafficOccupancy() {
        var options = propose(SwarmAgentArchetype.ASSAULT, List.of(
                WAYPOINT,
                new Vec2(Double.NaN, 1),
                new Vec2(5, Double.POSITIVE_INFINITY)));

        assertEquals(1, options.originalOccupancy());
        assertEquals(0, options.leftOccupancy());
        assertEquals(0, options.rightOccupancy());
    }

    @Test void rejectBadCoordinateAndNonFiniteGeometryWithoutInventingWaypoints() {
        var p=SwarmFourSpeciesRoutePolicy.propose(
                SwarmAgentArchetype.BREACHER,SELF,
                new Vec2(Double.NaN,0),TARGET,FORWARD,
                List.of(WAYPOINT),1,true,true);
        assertFalse(p.eligible());
        assertFalse(propose(SwarmAgentArchetype.FLANKER,List.of()).eligible());
        assertNull(SwarmFourSpeciesRoutePolicy.choose(
                null,true,true,0,0).destination());
    }
}
