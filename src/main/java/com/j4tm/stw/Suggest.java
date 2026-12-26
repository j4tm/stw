package com.j4tm.stw;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;

public class Suggest {
    public static final SuggestionProvider<CommandSourceStack> WHEELS =
            SuggestionProviders.serverOnly((server, context, builder) ->
                    SuggestionContext.suggest(Config.data.wheels().keySet().stream(), builder));
}