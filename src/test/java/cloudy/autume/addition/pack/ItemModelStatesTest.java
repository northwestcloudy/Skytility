package cloudy.autume.addition.pack;

import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class ItemModelStatesTest {
    private static Set<String> properties(String json) {
        return ItemModelStates.properties(JsonParser.parseString(json));
    }

    @Test
    void selectedAndCooldownAreDistinctFromRegularBowUse() {
        var shortbow = properties("""
                {"model":{"property":"selected","on_true":{"property":"minecraft:cooldown",
                "entries":[{"threshold":0.5,"model":{"type":"model","model":"example:cool"}}]}}}
                """);
        assertEquals(Set.of("selected", "cooldown"), shortbow);
        var bow = properties("""
                {"model":{"property":"minecraft:using_item","on_true":{"property":"minecraft:use_duration"}}}
                """);
        assertEquals(Set.of("using_item", "use_duration"), bow);
        assertFalse(bow.containsAll(shortbow));
    }

    @Test
    void presentationOnlyCasesDoNotBlockEquipmentButNestedStateMatters() {
        assertEquals(Set.of(), properties("""
                {"model":{"property":"display_context","cases":[{"when":["gui","ground"],"model":{"type":"model"}}]}}
                """));
        assertEquals(Set.of("broken", "fishing_rod/cast"), properties("""
                {"model":{"property":"minecraft:display_context","cases":[{"model":{"property":"broken"}}],
                "fallback":{"property":"minecraft:fishing_rod/cast"}}}
                """));
    }

    @Test
    void unrelatedComponentPredicatesDoNotCountAsTheSameState() {
        String attune = """
                {"model":{"property":"component","predicate":"custom_data","value":"{td_attune_mode:1}"}}
                """;
        assertNotEquals(properties(attune), properties(attune.replace("td_attune_mode", "other_mode")));
        assertNotEquals(properties(attune), properties(attune.replace("custom_data", "other_data")));
    }

    @Test
    void aMalformedOrOverlyDeepDefinitionIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> properties("{}"));
        for (String invalid : new String[]{"null", "[]", "{\"model\":42}", "{\"model\":null}"}) {
            assertThrows(IllegalArgumentException.class, () -> properties(invalid));
        }
        assertThrows(IllegalArgumentException.class,
                () -> properties("{\"model\":" + "[".repeat(60) + "{}" + "]".repeat(60) + "}"));
    }

    @Test
    void deeplyNestedSelectorValuesAreCheckedBeforeSerialization() {
        var definition = new JsonObject();
        var model = new JsonObject();
        definition.add("model", model);
        model.addProperty("property", "component");
        var node = model;
        for (int i = 0; i < 10_000; ++i) {
            var child = new JsonObject();
            node.add("value", child);
            node = child;
        }
        assertThrows(IllegalArgumentException.class, () -> ItemModelStates.properties(definition));
    }
}
