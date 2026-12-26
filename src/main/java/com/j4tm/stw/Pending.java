
package com.j4tm.stw;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

public class Pending {
    public static final int SPIN_TICKS = 82;

    private static final class Prize {
        String player;
        JsonElement stack;
        String effect;
        int seconds;
        int level;
        int ticksLeft;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Prize> PRIZES = new ArrayList<>();

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("stw_pending.json");
    }

    public static void load(MinecraftServer server) {
        PRIZES.clear();
        Path file = file(server);

        if (!Files.exists(file)) {
            return;
        }

        try {
            Prize[] saved = GSON.fromJson(Files.readString(file), Prize[].class);
            if (saved != null) {
                PRIZES.addAll(List.of(saved));
            }
        } catch (IOException | RuntimeException e) {
            STW.LOGGER.error(
                    "Could not read stw_pending.json, keeping a copy as .broken", e);

            try {
                Files.move(file,
                        file.resolveSibling("stw_pending.json.broken"),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                STW.LOGGER.error("Could not rename stw_pending.json", moveError);
            }
        }
    }

    private static boolean save(MinecraftServer server) {
        Path file = file(server);
        Path temp = file.resolveSibling("stw_pending.json.tmp");

        try {
            Files.writeString(temp, GSON.toJson(PRIZES));

            try {
                Files.move(temp, file,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file,
                        StandardCopyOption.REPLACE_EXISTING);
            }

            return true;
        } catch (IOException e) {
            STW.LOGGER.error("Could not save stw_pending.json", e);
            return false;
        } finally {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException e) {
                STW.LOGGER.warn("Could not clean up temporary pending file", e);
            }
        }
    }

    public static void add(ServerPlayer player, Config.Reward reward,
                           ItemStack stack, int delayTicks) {
        MinecraftServer server = player.level().getServer();

        Prize prize = new Prize();
        prize.player = player.getStringUUID();

        if (reward.isEffect()) {
            prize.effect = reward.effect();
            prize.seconds = reward.seconds();
            prize.level = reward.level();
        } else {
            prize.stack = Config.encode(stack, player.registryAccess());
        }

        prize.ticksLeft = delayTicks;
        PRIZES.add(prize);

        if (!save(server)) {
            PRIZES.remove(prize);

            if (reward.isEffect()) {
                applyEffect(player, prize, stack);
            } else {
                hand(player, stack);
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (PRIZES.isEmpty()) {
            return;
        }

        boolean changed = false;

        for (var iterator = PRIZES.iterator(); iterator.hasNext();) {
            Prize prize = iterator.next();

            if (prize.ticksLeft > 0) {
                prize.ticksLeft--;
                continue;
            }

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!player.getStringUUID().equals(prize.player)
                        || !player.isAlive()) {
                    continue;
                }

                if (prize.effect != null) {
                    var icon = Config.stack(
                            Config.Reward.ofEffect(
                                    prize.effect,
                                    prize.seconds,
                                    prize.level,
                                    1),
                            player.registryAccess());

                    if (!icon.isEmpty()) {
                        iterator.remove();
                        changed = true;
                        applyEffect(player, prize, icon);
                    }
                } else {
                    var result = ItemStack.CODEC.parse(
                            player.registryAccess()
                                    .createSerializationContext(JsonOps.INSTANCE),
                            prize.stack).result();

                    if (result.isPresent()) {
                        iterator.remove();
                        changed = true;
                        hand(player, result.get());
                    }
                }

                break;
            }
        }

        if (changed) {
            save(server);
        }
    }

    private static void hand(ServerPlayer player, ItemStack stack) {
        String count = stack.getCount() > 1
                ? stack.getCount() + " x " : "";

        announce(player, count + stack.getHoverName().getString());
        STW.give(player, stack);
    }

    private static void applyEffect(ServerPlayer player, Prize prize,
                                    ItemStack icon) {
        announce(player, icon.getHoverName().getString());

        Config.effect(prize.effect).ifPresent(effect -> {
            int ticks = effect.value().isInstantaneous()
                    ? 1 : prize.seconds * 20;

            player.addEffect(new MobEffectInstance(
                    effect, ticks, prize.level - 1));
        });
    }

    private static void announce(ServerPlayer player, String won) {
        player.sendSystemMessage(STW.prefixed(
                Component.literal("You won " + won + "!")
                        .withColor(0xFFAA00)));
    }
}
