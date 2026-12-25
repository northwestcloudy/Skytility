package cloudy.autume.addition;

import cloudy.autume.addition.i18n.ModText;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import org.slf4j.LoggerFactory;

import java.util.List;

/** Each free alias opens the same local screen, even when a different alias is taken. */
final class SettingsCommands {
    private SettingsCommands() { }

    static <S> void register(CommandDispatcher<S> dispatcher, Command<S> openSettings) {
        for (String alias : List.of("skytility", "qca", "qc")) {
            if (dispatcher.getRoot().getChild(alias) != null) {
                LoggerFactory.getLogger(ModText.DISPLAY_NAME).warn(
                        "Skipping client command /{} because another mod already registered it", alias);
                continue;
            }
            dispatcher.register(LiteralArgumentBuilder.<S>literal(alias).executes(openSettings));
        }
    }
}
