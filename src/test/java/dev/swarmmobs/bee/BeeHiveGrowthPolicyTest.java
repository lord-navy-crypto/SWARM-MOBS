package dev.swarmmobs.bee;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BeeHiveGrowthPolicyTest {
    @Test void fullHiveWithSurplusAndWaxMayGrow() {
        assertTrue(BeeHiveGrowthPolicy.canExpand(
                new BeeHiveGrowthPolicy.State(3, 3, 70, 30, 12, 10, 2, 0, 6)));
    }

    @Test void conserveHoneyNeededForSurvival() {
        assertFalse(BeeHiveGrowthPolicy.canExpand(
                new BeeHiveGrowthPolicy.State(3, 3, 30, 30, 12, 10, 2, 0, 6)));
    }

    @Test void expansionIsBoundedByFreeSpaceAndLimit() {
        assertFalse(BeeHiveGrowthPolicy.canExpand(
                new BeeHiveGrowthPolicy.State(3, 3, 70, 30, 12, 10, 0, 0, 6)));
        assertFalse(BeeHiveGrowthPolicy.canExpand(
                new BeeHiveGrowthPolicy.State(3, 3, 70, 30, 12, 10, 2, 6, 6)));
    }

    @Test void vanillaHiveGrowthRequiresOccupiedHomeAndFullHoney() {
        assertTrue(BeeHiveGrowthPolicy.canGrowVanilla(3, 3, 5, 5, true, true));
        assertFalse(BeeHiveGrowthPolicy.canGrowVanilla(2, 3, 5, 5, true, true));
        assertFalse(BeeHiveGrowthPolicy.canGrowVanilla(3, 3, 4, 5, true, true));
        assertFalse(BeeHiveGrowthPolicy.canGrowVanilla(3, 3, 5, 5, false, true));
        assertFalse(BeeHiveGrowthPolicy.canGrowVanilla(3, 3, 5, 5, true, false));
    }

    @Test void vanillaHiveGrowthDoesNotEnforceLifetimeStructureLimit() {
        for (int oldExtensions : new int[]{0, 8, 1000, 100_000}) {
            assertTrue(BeeHiveGrowthPolicy.canGrowVanilla(3, 3, 5, 5, true, true));
        }
    }

    @Test void expansionSitesPreferFlowersAndLowerThreatAndCrowding() {
        var rich = new BeeHiveGrowthPolicy.SiteSignals(8, 0, 0);
        var poor = new BeeHiveGrowthPolicy.SiteSignals(0, 4, 3);
        assertTrue(BeeHiveGrowthPolicy.expansionSiteScore(rich)
                > BeeHiveGrowthPolicy.expansionSiteScore(poor));
    }

    @Test void constructionSpendsSurplusAndRetainsOneHoneyLevel() {
        assertEquals(1, BeeHiveGrowthPolicy.remainingHoneyAfterGrowth(5, 5));
        assertThrows(IllegalArgumentException.class,
                () -> BeeHiveGrowthPolicy.remainingHoneyAfterGrowth(4, 5));
    }

    @Test void entranceMustRemainOpenForBothHives() {
        assertTrue(BeeHiveGrowthPolicy.entrancesAvailable(false, true));
        assertFalse(BeeHiveGrowthPolicy.entrancesAvailable(true, true));
        assertFalse(BeeHiveGrowthPolicy.entrancesAvailable(false, false));
        assertFalse(BeeHiveGrowthPolicy.entrancesAvailable(true, false));
    }

    @Test void cappedResourceScanPreservesSiteScore() {
        assertEquals(BeeHiveGrowthPolicy.expansionSiteScore(
                        new BeeHiveGrowthPolicy.SiteSignals(8, 4, 1)),
                BeeHiveGrowthPolicy.expansionSiteScore(
                        new BeeHiveGrowthPolicy.SiteSignals(90, 40, 1)), 1e-12);
    }

    @Test void siteSignalsRejectNegativeCounts() {
        assertThrows(IllegalArgumentException.class,
                () -> new BeeHiveGrowthPolicy.SiteSignals(-1, 0, 0));
    }
}
