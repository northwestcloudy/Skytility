package cloudy.autume.addition.inventory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ShardPlanningScreenLayoutTest {
    @Test
    void guideSelectionTakesPriorityOverLastPlanWithoutGuessingUnknownTargets() {
        var catalog = ShardFusionCatalog.instance();
        for (var shard : catalog.shards()) {
            assertEquals(shard.id(), ShardPlanningScreen.initialPlanTarget(catalog, shard.id(), "L4"));
        }
        assertEquals("C1", ShardPlanningScreen.initialPlanTarget(catalog, " c1 ", "L4"));
        assertEquals("L4", ShardPlanningScreen.initialPlanTarget(catalog, "", "L4"));
        assertEquals("L4", ShardPlanningScreen.initialPlanTarget(catalog, "C99999999", "L4"));
    }

    @Test
    void wideShardPageKeepsRateControlsBelowTheDetailViewport() {
        var layout = ShardPlanningScreen.shardPageLayout(12, 70, 924, 420);

        assertEquals(250, layout.listWidth());
        assertTrue(layout.detailViewportY() + layout.detailViewportHeight() < layout.rateY());
        assertTrue(layout.rateInputX() >= layout.detailX());
        assertTrue(layout.rateInputX() + layout.rateInputWidth() <= layout.saveX());
        assertTrue(layout.saveX() + layout.buttonWidth() < layout.resetX() + layout.buttonWidth());
        assertTrue(layout.resetX() + layout.buttonWidth() <= layout.detailX() + layout.detailWidth());
        assertTrue(layout.rateControlY() > 70 + 19);
    }

    @Test
    void narrowShardPageNeverLetsRateControlsEscapeTheDetailColumn() {
        var layout = ShardPlanningScreen.shardPageLayout(4, 60, 304, 160);

        assertTrue(layout.detailWidth() > 0);
        assertTrue(layout.rateInputWidth() > 0);
        assertTrue(layout.rateInputX() >= layout.detailX());
        assertTrue(layout.saveX() >= layout.rateInputX() + layout.rateInputWidth());
        assertTrue(layout.resetX() >= layout.saveX() + layout.buttonWidth());
        assertTrue(layout.resetX() + layout.buttonWidth() <= layout.detailX() + layout.detailWidth());
    }

    @Test
    void planControlsUseSeparateRowsBeforeTheyWouldOverlap() {
        var wide = ShardPlanningScreen.planControlsLayout(10, 50, 924);
        var narrow = ShardPlanningScreen.planControlsLayout(10, 50, 304);

        assertEquals(wide.fieldY(), wide.controlsY());
        assertTrue(narrow.controlsY() > narrow.fieldY());
        assertTrue(narrow.contentTop() > narrow.controlsY());
        assertTrue(narrow.controlsX() + narrow.buttonWidth() * 4 + 12 <= 10 + 304 - 8);
        assertTrue(narrow.quantityX() + narrow.quantityWidth() <= 10 + 304 - 8);
    }

    @Test
    void settingsUseOneColumnWhenTwoColumnsWouldOverlap() {
        var wide = ShardPlanningScreen.settingsLayout(10, 50, 924);
        var narrow = ShardPlanningScreen.settingsLayout(10, 50, 304);

        assertEquals(wide.leftFieldY(), wide.rightFieldY());
        assertTrue(narrow.rightFieldY() > narrow.leftFieldY());
        assertTrue(narrow.leftFieldX() + narrow.fieldWidth() <= 10 + 304 - 9);
        assertTrue(narrow.rightFieldX() + narrow.fieldWidth() <= 10 + 304 - 9);
        assertTrue(narrow.toggleY() > narrow.rightFieldY());
        assertTrue(narrow.tierY() > narrow.toggleY() + 27);
        assertTrue(narrow.priceY() > narrow.tierY());
        assertTrue(narrow.persistenceY() > narrow.priceY());
        assertTrue(narrow.clientOnlyY() > narrow.persistenceY());
        assertEquals(wide.toggleY(), wide.tierY());
    }

    @Test
    void shortShardSettingsPageShowsSafeFallbackInsteadOfOverflowingFields() {
        assertTrue(ShardPlanningScreen.settingsContentFits(250));
        assertTrue(!ShardPlanningScreen.settingsContentFits(249));
    }

    @Test
    void fusionLineCanvasGrowsInsteadOfStackingNodesOnItsLastRow() {
        int viewportHeight = 150;

        assertEquals(viewportHeight, ShardPlanningScreen.graphCanvasHeight(4, 924, viewportHeight));
        assertTrue(ShardPlanningScreen.graphCanvasHeight(24, 304, viewportHeight) > viewportHeight);
    }

    @Test
    void recipeFieldsUseTheSameNonOverflowingWidthAtEveryCallSite() {
        assertEquals(220, ShardPlanningScreen.recipeFieldWidth(924));
        assertEquals(132, ShardPlanningScreen.recipeFieldWidth(304));
        assertEquals(1, ShardPlanningScreen.recipeFieldWidth(40));
    }

    @Test
    void nonFiniteRatesCannotBeWrittenBackToSettings() {
        for (String raw : new String[]{"NaN", "Infinity", "-Infinity", "1e999", "", "not a number"}) {
            assertEquals(42.5, ShardPlanningScreen.parseDouble(raw, 42.5, 0, 100), raw);
        }
        assertEquals(100, ShardPlanningScreen.parseDouble("1,000", 42.5, 0, 100));
        assertEquals(0, ShardPlanningScreen.parseDouble("-1", 42.5, 0, 100));
    }

    @Test
    void pricesAndCacheLabelsBelongToTheSameRequest() {
        var mutable = new java.util.HashMap<String, Double>();
        mutable.put("C1", 30.0);
        var sell = new ShardPriceService.Quote(mutable, ShardPriceService.Availability.AVAILABLE, "sell · stale");
        mutable.put("C1", 45.0);
        var buy = new ShardPriceService.Quote(mutable, ShardPriceService.Availability.AVAILABLE, "buy");
        assertEquals(30.0, sell.prices().get("C1"));
        assertEquals("sell · stale", sell.source());
        assertEquals(45.0, buy.prices().get("C1"));
        assertEquals("buy", buy.source());
        assertTrue(ShardPriceService.Quote.FAILED.prices().isEmpty());
    }
}
