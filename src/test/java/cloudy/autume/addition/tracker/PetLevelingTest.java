package cloudy.autume.addition.tracker;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PetLevelingTest {
    @Test
    void calculatesAncientGoldenDragonCosmeticOverflowLevels() {
        var pet = new PetTracker.PetSnapshot("Golden Dragon", "200", "", "", "", true, 0xFFAA00);
        double total = PetLeveling.maximumXp(pet) + 3 * 1_886_700.0 + 100.0;
        assertEquals(203, PetLeveling.cosmeticLevel(pet, total));
    }

    @Test
    void keepsReceivedGoldenDragonLevelBeforeMaximumExperience() {
        var pet = new PetTracker.PetSnapshot("Golden Dragon", "141", "1.8m", "1.9m", "95.6",
                false, 0xFFAA00);
        assertEquals(141, PetLeveling.cosmeticLevel(pet, 130_700_000.0));
        assertEquals(141, PetLeveling.cosmeticLevel(pet, 0.0));
    }

    @Test
    void standardPetUsesRarityAdjustedLevelCurve() {
        var pet = new PetTracker.PetSnapshot("Enderman", "50", "12,000", "13,300", "90.2",
                false, 0xAA00AA);
        PetLeveling.Progress progress = PetLeveling.progress(pet);
        assertEquals(100, progress.maxLevel());
        assertTrue(progress.current() > 0);
        assertTrue(progress.current() < progress.maximum());
    }

    @Test
    void dragonPetsUseLevelTwoHundredCurve() {
        var pet = new PetTracker.PetSnapshot("Golden Dragon", "101", "0", "5,555", "0.0",
                false, 0xFFAA00);
        PetLeveling.Progress progress = PetLeveling.progress(pet);
        assertEquals(200, progress.maxLevel());
        assertTrue(progress.maximum() > 100_000_000);
        assertTrue(progress.current() < progress.maximum());
    }

    @Test
    void specialTiersDoNotBorrowAColorBasedXpCurve() {
        var special = new PetTracker.PetSnapshot("Phoenix", "100", "", "", "", true,
                "", 0xFF5555, PetTier.SPECIAL, "phoenix-one");
        var verySpecial = new PetTracker.PetSnapshot("Phoenix", "100", "", "", "", true,
                "", 0xFF5555, PetTier.VERY_SPECIAL, "phoenix-two");

        assertFalse(PetLeveling.progress(special).known());
        assertFalse(PetLeveling.progress(verySpecial).known());
        assertEquals(0.0, PetLeveling.maximumXp(special));
        assertEquals(100, PetLeveling.cosmeticLevel(verySpecial, 999_999_999.0));
    }

    @Test
    void cosmeticOverflowCannotWrapBelowTheRealLevel() {
        var dragon = new PetTracker.PetSnapshot("Golden Dragon", "200", "", "", "", true, 0xFFAA00);
        assertEquals(Integer.MAX_VALUE, PetLeveling.cosmeticLevel(dragon, Double.MAX_VALUE));
        assertEquals(200, PetLeveling.cosmeticLevel(dragon, Double.POSITIVE_INFINITY));
    }

    @Test
    void everySupportedTierIsMonotoneAcrossBothLevelCapsAndTheEggTransition() {
        for (PetTier tier : PetTier.values()) {
            for (int cap : new int[]{100, 200}) {
                double previous = 0;
                for (int level = 1; level <= cap + 1; level++) {
                    var pet = new PetTracker.PetSnapshot(cap == 200 ? "Golden Dragon" : "Sheep",
                            Integer.toString(level), "0", "1", "", false, "", 0, tier, "");
                    var p = PetLeveling.progress(pet);
                    assertEquals(tier.hasKnownLevelingCurve(), p.known());
                    assertTrue(p.current() >= previous && p.current() <= p.maximum());
                    if (level >= cap) assertEquals(p.maximum(), p.current());
                    if (cap == 200 && level == 101) assertEquals(previous, p.current());
                    previous = p.current();
                }
            }
        }
    }
}
