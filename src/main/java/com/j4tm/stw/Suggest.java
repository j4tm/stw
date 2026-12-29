package com.j4tm.stw;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;

public final class Suggest {
    private Suggest() {}

    public static final SuggestionProvider<CommandSourceStack> WHEELS =
            (context, builder) -> SharedSuggestionProvider.suggest(
                    Config.data.wheels().keySet().stream(), builder
            );
}