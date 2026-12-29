package com.j4tm.stw;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Editor {
    // base: the wheel as it was when editing began. edited: the unsaved version.
    private record Draft(Config.Wheel base, Config.Wheel edited) {
        boolean unsaved() {
            return !edited.equals(base);
        }
    }

    // Each admin has their own drafts, one per wheel
    private static final Map<UUID, Map<String, Draft>> DRAFTS = new HashMap<>();
    private static final Map<UUID, String> EDITING = new HashMap<>();

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            DRAFTS.clear();
            EDITING.clear();
        });
        PayloadTypeRegistry.clientboundPlay().register(EditorPayload.TYPE, EditorPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EditPayload.TYPE, EditPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(EditPayload.TYPE, (payload, context) ->
                edit(context.player(), payload));
    }

    // Returns this admin's draft, or null if the wheel no longer exists
    private static Draft draft(ServerPlayer player, String name) {
        Config.Wheel saved = name == null ? null : Config.data.wheels().get(name);
        if (saved == null) {
            return null;
        }
        var mine = DRAFTS.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        Draft draft = mine.get(name);
        // Without changes of your own, always show the latest saved wheel
        if (draft == null || !draft.unsaved()) {
            draft = new Draft(saved, saved);
            mine.put(name, draft);
        }
        return draft;
    }

    private static void discard(ServerPlayer player, String name) {
        var mine = DRAFTS.get(player.getUUID());
        if (mine != null) {
            mine.remove(name);
        }
    }

    private static List<Integer> visible(List<Config.Reward> rewards,
                                         HolderLookup.Provider registries) {
        var positions = new ArrayList<Integer>();
        for (int i = 0; i < rewards.size(); i++) {
            if (!Config.stack(rewards.get(i), registries).isEmpty()) {
                positions.add(i);
            }
        }
        return positions;
    }

    private static void tell(ServerPlayer player, String text) {
        player.sendSystemMessage(STW.prefixed(Component.literal(text)));
    }

    public static void start(ServerPlayer player, String name) {
        if (!ServerPlayNetworking.canSend(player, EditorPayload.TYPE)) {
            player.sendSystemMessage(STW.prefixed(Component.literal(
                    "Install STW on your computer to use the editor.").withColor(0xFF5555)));
            return;
        }
        Draft draft = draft(player, name);
        if (draft == null) {
            tell(player, "There is no wheel called " + name + ".");
            return;
        }
        Config.Wheel wheel = draft.edited();
        EDITING.put(player.getUUID(), name);
        open(player);
        int hidden = wheel.rewards().size()
                - visible(wheel.rewards(), player.registryAccess()).size();
        if (hidden > 0) {
            tell(player, hidden + " reward(s) are hidden because their item is missing."
                    + " They stay saved in stw.json.");
        }
    }

    public static void create(ServerPlayer player, String name) {
        if (!Config.validName(name)) {
            tell(player, "Use 1-24 lowercase letters, numbers, - or _ (not a command word).");
        } else if (Config.data.wheels().containsKey(name)) {
            tell(player, "That wheel already exists.");
        } else {
            var wheels = new LinkedHashMap<>(Config.data.wheels());
            wheels.put(name, new Config.Wheel(1440, "minecraft:emerald", 0,
                    Config.DEFAULT_REWARDS, null));
            if (saveNow(player, wheels)) {
                tell(player, "Created " + name + ". Set it up with /stw edit " + name);
            }
        }
    }

    public static void delete(ServerPlayer player, String name) {
        if (name.equals("daily")) {
            tell(player, "The daily wheel cannot be deleted.");
        } else if (!Config.data.wheels().containsKey(name)) {
            tell(player, "There is no wheel called " + name + ".");
        } else {
            var wheels = new LinkedHashMap<>(Config.data.wheels());
            wheels.remove(name);
            if (saveNow(player, wheels)) {
                discard(player, name);
                tell(player, "Deleted " + name + ".");
            }
        }
    }

    private static boolean saveNow(ServerPlayer player, Map<String, Config.Wheel> wheels) {
        if (!Config.save(new Config.Data(Config.VERSION, wheels))) {
            tell(player, "Could not save. Check stw.json and the server log.");
            return false;
        }
        return true;
    }

    private static void open(ServerPlayer player) {
        String name = EDITING.get(player.getUUID());
        Draft draft = draft(player, name);
        if (draft == null) {
            return;
        }
        Config.Wheel d = draft.edited();
        var stacks = new ArrayList<ItemStack>();
        var weights = new ArrayList<Integer>();
        var effects = new ArrayList<Boolean>();
        for (int i : visible(d.rewards(), player.registryAccess())) {
            Config.Reward reward = d.rewards().get(i);
            stacks.add(Config.stack(reward, player.registryAccess()));
            weights.add(reward.weight());
            effects.add(reward.isEffect());
        }

        ItemStack costStack = Config.costStack(d, player.registryAccess());
        if (costStack.isEmpty()) {
            costStack = new ItemStack(Items.BARRIER);
            costStack.set(DataComponents.CUSTOM_NAME,
                    Component.literal("Missing: " + d.costItem()));
        }

        ServerPlayNetworking.send(player, new EditorPayload(name, stacks, weights, costStack,
                d.costAmount(), d.cooldownMinutes(), draft.unsaved(), effects));
    }

    private static ItemStack picked(ServerPlayer player, EditPayload payload) {
        var inventory = player.getInventory();
        int slot = payload.index();
        if (slot >= 0) {
            return slot < inventory.getContainerSize()
                    ? inventory.getItem(slot).copy() : ItemStack.EMPTY;
        }
        try {
            return new ItemStack(Config.item(payload.item()));
        } catch (IllegalArgumentException e) {
            return ItemStack.EMPTY;
        }
    }

    // Publishes only this wheel, and never overwrites another admin's save
    private static void save(ServerPlayer player, String name, Draft draft) {
        if (!draft.base().equals(Config.data.wheels().get(name))) {
            player.sendSystemMessage(STW.prefixed(Component.literal(
                    "Not saved: this wheel changed while you were editing. "
                    + "Press Discard, then redo your changes.").withColor(0xFF5555)));
            return;
        }
        var wheels = new LinkedHashMap<>(Config.data.wheels());
        wheels.put(name, draft.edited());
        if (Config.save(new Config.Data(Config.VERSION, wheels))) {
            discard(player, name);
            tell(player, "Saved " + name + ".");
        } else {
            tell(player, Config.broken ? "Not saved. Fix stw.json, then run /stw reload."
                    : "Could not save. Check the server log.");
        }
    }

    private static void edit(ServerPlayer player, EditPayload payload) {
        if (!player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return;
        }

        int action = payload.action();
        int index = payload.index();
        String name = EDITING.get(player.getUUID());
        Draft draft = draft(player, name);
        if (draft == null) {
            tell(player, "That wheel no longer exists.");
            return;
        }
        Config.Wheel old = draft.edited();

        if (action == 12) {
            save(player, name, draft);
            open(player);
            return;
        }
        if (action == 13) {
            discard(player, name);
            open(player);
            return;
        }

        var rewards = new ArrayList<>(old.rewards());
        String costItem = old.costItem();
        var costStack = old.costStack();
        int cost = old.costAmount();
        int minutes = old.cooldownMinutes();

        if (action >= 1 && action <= 5) {
            var shown = visible(rewards, player.registryAccess());
            if (index < 0 || index >= shown.size()) {
                return;
            }
            int position = shown.get(index);
            Config.Reward r = rewards.get(position);
            int weight = r.weight();
            if (action == 4) weight = Math.max(1, weight - (weight > 10 ? 5 : 1));
            if (action == 5) weight = Math.min(10000, weight + (weight >= 10 ? 5 : 1));

            if (action == 1) {
                rewards.remove(position);
            } else if (r.isEffect()) {
                int seconds = r.seconds();
                if (action == 2) seconds = Math.max(5, seconds - 10);
                if (action == 3) seconds = Math.min(3600, seconds + 10);
                rewards.set(position, Config.Reward.ofEffect(r.effect(), seconds, r.level(), weight));
            } else {
                int max = Config.stack(r, player.registryAccess()).getMaxStackSize();
                int count = r.count();
                if (action == 2) count = Math.max(1, count - 1);
                if (action == 3) count = Math.min(max, count + 1);
                rewards.set(position, new Config.Reward(r.item(), count, weight, r.stack()));
            }
        }

        if (action == 14 && Config.effect(payload.item()).isPresent()) {
            rewards.add(Config.Reward.ofEffect(payload.item(), 30, 1, 10));
        }

        if (action == 15) {
            var shown = visible(rewards, player.registryAccess());
            if (index < 0 || index >= shown.size()) {
                return;
            }
            int position = shown.get(index);
            Config.Reward r = rewards.get(position);
            if (r.isEffect()) {
                rewards.set(position, Config.Reward.ofEffect(
                        r.effect(), r.seconds(), r.level() % 3 + 1, r.weight()));
            }
        }

        if (action == 0 || action == 6) {
            ItemStack stack = picked(player, payload);
            if (stack.isEmpty()) {
                return;
            }
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            boolean fromInventory = index >= 0;

            if (action == 0) {
                rewards.add(new Config.Reward(id, stack.getCount(), 10,
                        fromInventory ? Config.encode(stack, player.registryAccess()) : null));
            } else {
                costItem = id;
                stack.setCount(1);
                costStack = fromInventory
                        ? Config.encode(stack, player.registryAccess()) : null;
            }
        }

        if (action == 7) cost = Math.max(0, cost - 1);
        if (action == 8) cost++;
        if (action == 9) minutes = Math.max(0, minutes - 60);
        if (action == 10) minutes = minutes < 60 ? 60 : minutes + 60;

        boolean tooMany = (action == 0 || action == 14) && rewards.size() > 16;
        boolean removedLast = action == 1
                && visible(rewards, player.registryAccess()).isEmpty();
        boolean unlimited = (action == 7 || action == 9) && cost == 0 && minutes == 0;

        if (tooMany || removedLast) {
            tell(player, "The wheel needs 1 to 16 rewards (hidden ones count toward 16).");
        } else if (unlimited) {
            tell(player, "A wheel needs a cost or a cooldown.");
        } else {
            Config.Wheel edited = action == 11
                    ? new Config.Wheel(minutes, costItem, cost, Config.DEFAULT_REWARDS, costStack)
                    : new Config.Wheel(minutes, costItem, cost, rewards, costStack);
            DRAFTS.get(player.getUUID()).put(name, new Draft(draft.base(), edited));
        }
        open(player);
    }
}