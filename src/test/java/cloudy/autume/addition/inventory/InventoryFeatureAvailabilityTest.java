package cloudy.autume.addition.inventory;

import cloudy.autume.addition.config.ModConfig;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class InventoryFeatureAvailabilityTest {
    @Test
    void cursorMemoryDependsOnlyOnItsOwnFeatureSwitch() {
        ModConfig.Inventory config = new ModConfig.Inventory();

        assertTrue(CursorPositionSaver.enabled(config));
        config.saveCursorPosition = false;
        assertFalse(CursorPositionSaver.enabled(config));
    }

    @Test
    void itemTimestampsDependOnlyOnTheirOwnSwitchAndSkyBlockContext() {
        ModConfig.Inventory config = new ModConfig.Inventory();

        assertTrue(ItemTimestampTooltip.enabled(config, true));
        assertFalse(ItemTimestampTooltip.enabled(config, false));
        config.itemTimestamps = false;
        assertFalse(ItemTimestampTooltip.enabled(config, true));
    }

    @Test
    void retiredFirmamentHandoffIsNotPartOfTheSavedInventorySchema() {
        assertFalse(Arrays.stream(ModConfig.Inventory.class.getFields())
                .anyMatch(field -> field.getName().equals("yieldToFirmament")));

        Gson gson = new Gson();
        ModConfig legacy = gson.fromJson("""
                {"inventory":{"yieldToFirmament":true,"itemTimestamps":false}}
                """, ModConfig.class);
        legacy.normalize();

        assertFalse(legacy.inventory.itemTimestamps);
        assertFalse(gson.toJson(legacy).contains("yieldToFirmament"));
    }

    @Test
    void outOfRangeTooltipTimersCannotBreakRenderingOrCreateARelativeExpiry() {
        var lines = new ArrayList<Component>();
        lines.add(Component.literal("Ends in: 999999999999999999999999s"));
        lines.add(Component.literal("Time left: 9223372036854775807d"));
        lines.add(Component.literal("Event lasts for 12s"));
        ItemTimestampTooltip.appendCountdowns(lines);
        assertEquals(3, lines.size());
    }

    @Test
    void extendedItemYearsHaveAFallbackEvenWithRfcSelected() {
        var ordinary = Instant.EPOCH.atZone(ZoneOffset.UTC);
        assertEquals(DateTimeFormatter.RFC_1123_DATE_TIME.format(ordinary),
                ItemTimestampTooltip.format(ordinary, "RFC"));
        for (long ms : new long[]{Long.MIN_VALUE, Long.MAX_VALUE}) {
            var extended = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC);
            assertEquals(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(extended),
                    ItemTimestampTooltip.format(extended, "RFC"));
        }
    }
}
