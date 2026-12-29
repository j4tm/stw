package com.j4tm.stw;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;

public class Odds {
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("stw")
                        .then(Commands.literal("odds")
                                .executes(context -> {
                                    show(context.getSource().getPlayerOrException(), "daily");
                                    return 1;
                                })
                                .then(Commands.argument("wheel", StringArgumentType.word())
                                        .suggests(Suggest.WHEELS)
                                        .executes(context -> {
                                            show(context.getSource().getPlayerOrException(),
                                                    StringArgumentType.getString(context, "wheel"));
                                            return 1;
                                        })))));
    }

    private static void show(ServerPlayer player, String name) {
        Config.Wheel wheel = Config.data.wheels().get(name);

        if (!Config.usable) {
            player.sendSystemMessage(STW.prefixed(
                    Component.literal("Spins are paused. Tell an admin.")));
            return;
        }

        if (wheel == null) {
            player.sendSystemMessage(STW.prefixed(
                    Component.literal("There is no wheel called " + name + ".")));
            return;
        }

        var stacks = new ArrayList<ItemStack>();
        var weights = new ArrayList<Integer>();

        for (Config.Reward reward : wheel.rewards()) {
            ItemStack stack = Config.stack(reward, player.registryAccess());

            if (!stack.isEmpty()) {
                stacks.add(stack);
                weights.add(reward.weight());
            }
        }

        if (stacks.isEmpty()) {
            player.sendSystemMessage(STW.prefixed(
                    Component.literal("No valid rewards are available for this wheel.")
                            .withColor(0xFF5555)));
            return;
        }

        int total = weights.stream().mapToInt(Integer::intValue).sum();

        if (total <= 0) {
            player.sendSystemMessage(STW.prefixed(
                    Component.literal("Could not calculate reward odds.")
                            .withColor(0xFF5555)));
            return;
        }

        player.sendSystemMessage(STW.prefixed(
                Component.literal("Odds for " + name + ":").withColor(0xFFAA00)));

        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            String count = stack.getCount() > 1
                    ? stack.getCount() + " x " : "";

            String chance = String.format(
                    java.util.Locale.ROOT,
                    "  %.1f%%",
                    100.0 * weights.get(i) / total
            );

            player.sendSystemMessage(Component.literal("  " + count)
                    .append(stack.getHoverName())
                    .append(Component.literal(chance).withColor(0xAAAAAA)));
        }
    }
}