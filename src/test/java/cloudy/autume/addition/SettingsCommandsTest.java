package cloudy.autume.addition;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class SettingsCommandsTest {
    private static final List<String> ALIASES = List.of("skytility", "qca", "qc");

    @Test
    void newAndLegacyAliasesOpenTheSameScreenOncePerCommand() throws CommandSyntaxException {
        var dispatcher = new CommandDispatcher<Object>();
        var opens = new AtomicInteger();
        SettingsCommands.register(dispatcher, context -> opens.incrementAndGet());
        for (String alias : ALIASES) {
            assertEquals(opens.get() + 1, dispatcher.execute(alias, this));
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(alias + " extra", this));
        }
        assertEquals(3, opens.get());
    }

    @Test
    void anOccupiedAliasDoesNotSuppressOrReplaceTheOtherAliases() throws CommandSyntaxException {
        for (String occupied : ALIASES) {
            var dispatcher = new CommandDispatcher<Object>();
            dispatcher.register(LiteralArgumentBuilder.literal(occupied).executes(context -> 2));
            SettingsCommands.register(dispatcher, context -> 1);
            for (String alias : ALIASES) {
                assertEquals(alias.equals(occupied) ? 2 : 1, dispatcher.execute(alias, this));
            }
        }
    }
}
