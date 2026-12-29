package com.j4tm.stw;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

public class STW implements ModInitializer {
    public static final String MOD_ID = "stw";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // Chat colors
    private static final int RED = 0xFF5555;
    private static final int GREEN = 0x55FF55;
    private static final int WHITE = 0xFFFFFF;

    private static final Set<UUID> REMINDED = new HashSet<>();

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            Config.usable = false;
            Config.load();
        });
        ServerLifecycleEvents.SERVER_STARTED.register(Pending::load);
        ServerTickEvents.END_SERVER_TICK.register(Pending::tick);
        PayloadTypeRegistry.clientboundPlay().register(WheelPayload.TYPE, WheelPayload.CODEC);
        Editor.register();
        Odds.register();

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("stw")
                    .executes(context -> {
                        spinWheel(context.getSource().getPlayerOrException(), "daily");
                        return 1;
                    })
                    .then(Commands.literal("edit").requires(Commands.hasPermission(
                            new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                            .executes(context -> {
                                Editor.start(context.getSource().getPlayerOrException(), "daily");
                                return 1;
                            })
                            .then(Commands.argument("name", StringArgumentType.word()).suggests(Suggest.WHEELS)
                                    .executes(context -> {
                                        Editor.start(context.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(context, "name"));
                                        return 1;
                                    })))
                    .then(Commands.literal("create").requires(Commands.hasPermission(
                            new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                            .then(Commands.argument("name", StringArgumentType.word())
                                    .executes(context -> {
                                        Editor.create(context.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(context, "name"));
                                        return 1;
                                    })))
                    .then(Commands.literal("delete").requires(Commands.hasPermission(
                            new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                            .then(Commands.argument("name", StringArgumentType.word()).suggests(Suggest.WHEELS)
                                    .executes(context -> {
                                        Editor.delete(context.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(context, "name"));
                                        return 1;
                                    })))
                    .then(Commands.literal("reload").requires(Commands.hasPermission(
                            new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                            .executes(context -> {
                                String result = Config.load() ? "STW reloaded."
                                        : "Error in stw.json. Old settings kept.";
                                context.getSource().sendSuccess(
                                        () -> prefixed(Component.literal(result)), false);
                                return 1;
                            }))
                    .then(Commands.argument("wheel", StringArgumentType.word()).suggests(Suggest.WHEELS)
                            .executes(context -> {
                                spinWheel(context.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(context, "wheel"));
                                return 1;
                            })));
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 100 == 0) {
                remind(server);
            }
        });
    }

    private static Path claimsFile(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("stw_daily.properties");
    }

    private static Properties loadClaims(Path file) throws IOException {
        Properties claims = new Properties();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                claims.load(reader);
            }
        }
        return claims;
    }

    private static String claimKey(ServerPlayer player, String name) {
        return name.equals("daily") ? player.getStringUUID()
                : player.getStringUUID() + "." + name;
    }

    private static long timeLeft(Properties claims, ServerPlayer player,
            String name, Config.Wheel wheel) {
        String key = claimKey(player, name);
        long last;

        try {
            last = Long.parseLong(claims.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            STW.LOGGER.warn("Invalid cooldown timestamp for {}", key);
            claims.remove(key);
            return 0;
        }

        if (last < 0) {
            STW.LOGGER.warn("Negative cooldown timestamp for {}", key);
            claims.remove(key);
            return 0;
        }

        long cooldown = Duration.ofMinutes(wheel.cooldownMinutes()).toMillis();
        long elapsed = Math.max(0, System.currentTimeMillis() - last);

        return Math.max(0, cooldown - elapsed);
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(prefixed(Component.literal(text)));
    }

    private static void spinWheel(ServerPlayer player, String name) {
        if (!Config.usable) {
            tell(player, player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                    ? "Spins are paused. Fix stw.json, then run /stw reload."
                    : "Spins are paused. Tell an admin.");
            return;
        }
        Config.Wheel wheel = Config.data.wheels().get(name);
        if (wheel == null) {
            tell(player, "There is no wheel called " + name + ".");
            return;
        }
        var stacks = new ArrayList<ItemStack>();
        var weights = new ArrayList<Integer>();
        var rewards = new ArrayList<Config.Reward>();
        for (Config.Reward reward : wheel.rewards()) {
            ItemStack stack = Config.stack(reward, player.registryAccess());
            if (!stack.isEmpty()) {
                stacks.add(stack);
                weights.add(reward.weight());
                rewards.add(reward);
            }
        }
        if (stacks.isEmpty()) {
            tell(player, "Spin unavailable. Tell an admin.");
            return;
        }

        Path file = claimsFile(player.level().getServer());
        Properties claims = null;
        try {
            if (wheel.cooldownMinutes() > 0) {
                claims = loadClaims(file);
                long left = timeLeft(claims, player, name, wheel);
                if (left > 0) {
                    Duration wait = Duration.ofSeconds((left + 999) / 1000);
                    String timer = wait.toHours() + "h " + wait.toMinutesPart() + "m "
                            + wait.toSecondsPart() + "s";
                    player.sendSystemMessage(prefixed(Component.literal("Next spin in ")
                            .withColor(RED)
                            .append(Component.literal(timer).withColor(WHITE))));
                    return;
                }
            }

            var payment = new ArrayList<ItemStack>();
            if (wheel.costAmount() > 0 && !findPayment(player, wheel, payment)) {
                return;
            }

            if (claims != null) {
                claims.setProperty(claimKey(player, name),
                        Long.toString(System.currentTimeMillis()));

                Path temp = file.resolveSibling("stw_daily.properties.tmp");

                try {
                    try (Writer writer = Files.newBufferedWriter(temp)) {
                        claims.store(writer, "STW spins");
                    }

                    try {
                        Files.move(temp, file,
                                StandardCopyOption.REPLACE_EXISTING,
                                StandardCopyOption.ATOMIC_MOVE);
                    } catch (AtomicMoveNotSupportedException e) {
                        Files.move(temp, file,
                                StandardCopyOption.REPLACE_EXISTING);
                    }
                } finally {
                    Files.deleteIfExists(temp);
                }
            }

            int owed = wheel.costAmount();
            for (ItemStack stack : payment) {
                int taken = Math.min(owed, stack.getCount());
                stack.shrink(taken);
                owed -= taken;
            }
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.error("Could not use the spin file", e);
            tell(player, "Spin unavailable. Tell an admin.");
            return;
        }

        if (name.equals("daily")) {
            REMINDED.remove(player.getUUID());
        }
        spin(player, rewards, stacks, weights);
    }

    private static boolean findPayment(ServerPlayer player, Config.Wheel wheel,
            List<ItemStack> payment) {
        ItemStack wanted = Config.costStack(wheel, player.registryAccess());
        if (wanted.isEmpty()) {
            tell(player, "This wheel is unavailable. Tell an admin.");
            return false;
        }
        boolean custom = wheel.costStack() != null;
        var inventory = player.getInventory();
        int owned = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            boolean same = custom ? ItemStack.isSameItemSameComponents(stack, wanted)
                    : stack.getItem() == wanted.getItem();
            if (same) {
                payment.add(stack);
                owned += stack.getCount();
            }
        }
        if (owned < wheel.costAmount()) {
            player.sendSystemMessage(prefixed(Component.literal("This spin costs "
                    + wheel.costAmount() + " x " + wanted.getHoverName().getString()
                    + ". You have " + owned + ".").withColor(RED)));
            return false;
        }
        return true;
    }

    private static void remind(MinecraftServer server) {
        REMINDED.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        Config.Wheel daily = Config.data.wheels().get("daily");
        if (!Config.usable || daily.cooldownMinutes() == 0) {
            return;
        }
        try {
            Properties claims = loadClaims(claimsFile(server));
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (timeLeft(claims, player, "daily", daily) <= 0
                        && REMINDED.add(player.getUUID())) {
                    player.sendSystemMessage(prefixed(Component.literal(
                            "Your daily spin is ready! Type /stw to play.").withColor(GREEN)));
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.error("Could not check daily spins", e);
        }
    }

    private static void spin(ServerPlayer player, List<Config.Reward> rewards,
            List<ItemStack> stacks, List<Integer> weights) {
        int total = weights.stream().mapToInt(Integer::intValue).sum();
        int roll = player.getRandom().nextInt(total);

        for (int i = 0; i < stacks.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) {
                if (ServerPlayNetworking.canSend(player, WheelPayload.TYPE)) {
                    Pending.add(player, rewards.get(i), stacks.get(i).copy(), Pending.SPIN_TICKS);
                    ServerPlayNetworking.send(player, new WheelPayload(stacks, i));
                } else {
                    Pending.add(player, rewards.get(i), stacks.get(i).copy(), 0);
                }
                return;
            }
        }
    }

    static void give(ServerPlayer player, ItemStack stack) {
        player.getInventory().add(stack);
        if (!stack.isEmpty()) {
            player.level().addFreshEntity(new ItemEntity(
                    player.level(), player.getX(), player.getY(), player.getZ(), stack));
        }
    }

    public static MutableComponent title() {
        return Component.literal("STW").withStyle(style -> style.withBold(true).withItalic(true).withColor(0xAA55FF));
    }

    public static MutableComponent prefixed(Component message) {
        return Component.empty().append(title()).append(" ").append(message);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}