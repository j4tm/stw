package com.j4tm.stw;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class Config {
    public record Reward(String item, int count, int weight, JsonElement stack,
            String effect, Integer seconds, Integer level) {
        public Reward(String item, int count, int weight, JsonElement stack) {
            this(item, count, weight, stack, null, null, null);
        }

        public static Reward ofEffect(String effect, int seconds, int level, int weight) {
            return new Reward(null, 0, weight, null, effect, seconds, level);
        }

        public boolean isEffect() {
            return effect != null;
        }
    }

    public record Wheel(int cooldownMinutes, String costItem, int costAmount,
            List<Reward> rewards, JsonElement costStack) {
    }

    public record Data(int version, Map<String, Wheel> wheels) {
    }

    public static final int VERSION = 2;
    private static final Set<String> RESERVED = Set.of("edit", "reload", "create", "delete", "odds");

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final List<Reward> DEFAULT_REWARDS = List.of(
            plain("minecraft:bread", 8, 30),
            plain("minecraft:torch", 16, 25),
            plain("minecraft:iron_ingot", 8, 20),
            plain("minecraft:gold_ingot", 4, 12),
            plain("minecraft:experience_bottle", 8, 8),
            plain("minecraft:emerald", 2, 4),
            plain("minecraft:diamond", 1, 1));

    public static final Data DEFAULTS = twoWheels(
            new Wheel(1440, "minecraft:emerald", 0, DEFAULT_REWARDS, null),
            new Wheel(0, "minecraft:emerald", 5, DEFAULT_REWARDS, null));

    private static Data twoWheels(Wheel daily, Wheel lucky) {
        var wheels = new LinkedHashMap<String, Wheel>();
        wheels.put("daily", daily);
        wheels.put("lucky", lucky);
        return new Data(VERSION, wheels);
    }

    public static boolean validName(String name) {
        return name.matches("[a-z0-9_-]{1,24}") && !RESERVED.contains(name);
    }

    public static Data data = DEFAULTS;

    public static boolean broken = false;

    // False until the file has loaded correctly since the server started
    public static boolean usable = false;

    private static Reward plain(String item, int count, int weight) {
        return new Reward(item, count, weight, null);
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("stw.json");
    }

    public static boolean load() {
        try {
            if (!Files.exists(file())) {
                Files.writeString(file(), GSON.toJson(DEFAULTS));
            }
            String text = Files.readString(file());
            JsonObject json = JsonParser.parseString(text).getAsJsonObject();
            boolean old = !json.has("wheels");
            Data loaded = old ? upgrade(json) : GSON.fromJson(json, Data.class);
            check(loaded);
            if (old) {
                Files.writeString(file().resolveSibling("stw.json.v1.bak"), text);
                Files.writeString(file(), GSON.toJson(loaded));
            }
            data = loaded;
            broken = false;
            usable = true;
            warnMissing(loaded);
            return true;
        } catch (IOException | RuntimeException e) {
            broken = true;
            STW.LOGGER.error("Could not load stw.json", e);
            return false;
        }
    }

    private static Data upgrade(JsonObject json) {
        Wheel old = GSON.fromJson(json, Wheel.class);
        return twoWheels(
                new Wheel(old.cooldownMinutes(), old.costItem(), 0, old.rewards(), null),
                new Wheel(0, old.costItem(), old.costAmount(), old.rewards(), old.costStack()));
    }

    public static boolean save(Data next) {
        if (broken) {
            return false;
        }

        Path target = file();
        Path temp = target.resolveSibling("stw.json.tmp");

        try {
            check(next);
            Files.writeString(temp, GSON.toJson(next));

            try {
                Files.move(temp, target,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target,
                        StandardCopyOption.REPLACE_EXISTING);
            }

            data = next;
            return true;
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException cleanupError) {
                e.addSuppressed(cleanupError);
            }

            STW.LOGGER.error("Could not save stw.json", e);
            return false;
        }
    }

    public static Item item(String id) {
        Identifier key = Identifier.tryParse(id);
        Item item = key == null ? Items.AIR
                : BuiltInRegistries.ITEM.getOptional(key).orElse(Items.AIR);
        if (item == Items.AIR) {
            throw new IllegalArgumentException("Unknown item: " + id);
        }
        return item;
    }

    public static JsonElement encode(ItemStack stack, HolderLookup.Provider registries) {
        return ItemStack.CODEC.encodeStart(
                registries.createSerializationContext(JsonOps.INSTANCE), stack).getOrThrow();
    }

    private static ItemStack decode(String id, JsonElement json, HolderLookup.Provider registries) {
        if (json == null) {
            return new ItemStack(item(id));
        }
        return ItemStack.CODEC.parse(
                registries.createSerializationContext(JsonOps.INSTANCE), json).getOrThrow();
    }

    public static Optional<Holder.Reference<MobEffect>> effect(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null ? Optional.empty() : BuiltInRegistries.MOB_EFFECT.get(key);
    }

    private static ItemStack effectIcon(Reward reward) {
        var found = effect(reward.effect());
        if (found.isEmpty()) {
            return ItemStack.EMPTY;
        }
        var name = Component.empty().append(found.get().value().getDisplayName());
        if (reward.level() > 1) {
            name.append(" " + reward.level());
        }
        name.append(" " + reward.seconds() + "s");
        ItemStack icon = new ItemStack(Items.POTION);
        icon.set(DataComponents.CUSTOM_NAME, name);
        CompoundTag tag = new CompoundTag();
        tag.putString("stw_effect", reward.effect());
        icon.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return icon;
    }

    public static ItemStack stack(Reward reward, HolderLookup.Provider registries) {
        if (reward.isEffect()) {
            return effectIcon(reward);
        }
        try {
            ItemStack stack = decode(reward.item(), reward.stack(), registries);
            stack.setCount(Math.min(reward.count(), stack.getMaxStackSize()));
            return stack;
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    public static ItemStack costStack(Wheel w, HolderLookup.Provider registries) {
        try {
            return decode(w.costItem(), w.costStack(), registries);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    private static void warnMissing(Data d) {
        for (Wheel w : d.wheels().values()) {
            for (Reward r : w.rewards()) {
                if (!r.isEffect()) {
                    warnIfMissing(r.item());
                } else if (effect(r.effect()).isEmpty()) {
                    STW.LOGGER.warn("Skipping missing effect (kept in stw.json): {}", r.effect());
                }
            }
            warnIfMissing(w.costItem());
        }
    }

    private static void warnIfMissing(String id) {
        try {
            item(id);
        } catch (IllegalArgumentException e) {
            STW.LOGGER.warn("Skipping missing item (kept in stw.json): {}", id);
        }
    }

    private static void check(Data d) {
        if (d == null || d.wheels() == null) {
            throw new IllegalArgumentException("Config or wheels cannot be null");
        }

        if (d.version() != VERSION) {
            throw new IllegalArgumentException("Unsupported config version: " + d.version());
        }

        if (!d.wheels().containsKey("daily")) {
            throw new IllegalArgumentException("A wheel called daily is required");
        }

        d.wheels().forEach((name, w) -> {
            if (!validName(name)) {
                throw new IllegalArgumentException("Bad wheel name: " + name);
            }

            if (w == null) {
                throw new IllegalArgumentException(name + ": wheel cannot be null");
            }

            if (w.cooldownMinutes() < 0 || w.costAmount() < 0
                    || (w.cooldownMinutes() == 0 && w.costAmount() == 0)) {
                throw new IllegalArgumentException(name + ": needs a cooldown or a cost");
            }

            checkId(w.costItem());

            if (w.rewards() == null || w.rewards().isEmpty()
                    || w.rewards().size() > 16) {
                throw new IllegalArgumentException(name + ": use 1 to 16 rewards");
            }

            for (Reward r : w.rewards()) {
                if (r == null) {
                    throw new IllegalArgumentException(name + ": reward cannot be null");
                }

                if (r.weight() < 1 || r.weight() > 10000) {
                    throw new IllegalArgumentException(name + ": weight must be 1 to 10000");
                }

                if (r.isEffect()) {
                    checkId(r.effect());

                    if (r.seconds() == null || r.seconds() < 1 || r.seconds() > 3600
                            || r.level() == null || r.level() < 1 || r.level() > 5) {
                        throw new IllegalArgumentException(
                                "Use 1-3600 seconds and level 1-5: " + r.effect());
                    }
                } else {
                    checkId(r.item());

                    if (r.count() < 1 || r.count() > 64) {
                        throw new IllegalArgumentException("Bad count: " + r.item());
                    }
                }
            }
        });
    }

    private static void checkId(String id) {
        if (Identifier.tryParse(id) == null) {
            throw new IllegalArgumentException("Bad item ID: " + id);
        }
    }
}