package com.j4tm.stw.client;

import com.j4tm.stw.EditPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ItemPickerScreen extends Screen {
    private static final int COLUMNS = 9;
    private static final int SIZE = 45;

    private record Entry(ItemStack stack, int slot, String id) {
    }

    private final Screen parent;
    private final int action;
    private final List<Entry> shown = new ArrayList<>();
    private final List<Button> cells = new ArrayList<>();
    private Button previous;
    private Button next;
    private boolean inventory = false;
    private String query = "";
    private int page = 0;

    public ItemPickerScreen(Screen parent, int action) {
        super(Component.literal("Pick an item"));
        this.parent = parent;
        this.action = action;
    }

    private Button button(String label, int x, int y, int w, Runnable run) {
        String tip = switch (label) {
            case "<" -> "Previous page";
            case ">" -> "Next page";
            case "Back" -> "Return to the editor";
            default -> "Switch item list";
        };
        return addRenderableWidget(Button.builder(Component.literal(label), b -> run.run())
                .tooltip(Tooltip.create(Component.literal(tip)))
                .bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        int left = width / 2 - 90;
        cells.clear();

        EditBox search = new EditBox(font, left, 20, 180, 20, Component.literal("Search"));
        search.setValue(query);
        search.setResponder(text -> {
            query = text;
            page = 0;
            refresh();
        });
        addRenderableWidget(search);

        for (int i = 0; i < SIZE; i++) {
            int cell = i;
            cells.add(button("", left + (i % COLUMNS) * 20, 46 + (i / COLUMNS) * 20, 20,
                    () -> choose(cell)));
        }

        previous = button("<", left, 150, 20, () -> {
            page--;
            refresh();
        });
        next = button(">", left + 160, 150, 20, () -> {
            page++;
            refresh();
        });
        button(inventory ? "Show all items" : "Show my inventory", left + 24, 150, 132, () -> {
            inventory = !inventory;
            page = 0;
            rebuildWidgets();
        });
        button("Back", left + 50, 174, 80, this::onClose);

        refresh();
    }

    private void refresh() {
        shown.clear();
        String wanted = query.toLowerCase(Locale.ROOT);

        if (inventory) {
            var items = Minecraft.getInstance().player.getInventory();
            for (int slot = 0; slot < items.getContainerSize(); slot++) {
                add(items.getItem(slot), slot, wanted);
            }
        } else {
            BuiltInRegistries.ITEM.stream()
                    .filter(item -> item != Items.AIR)
                    .forEach(item -> add(new ItemStack(item), -1, wanted));
        }

        int last = Math.max(0, (shown.size() - 1) / SIZE);
        page = Math.max(0, Math.min(page, last));
        previous.active = page > 0;
        next.active = page < last;

        for (int i = 0; i < SIZE; i++) {
            int index = page * SIZE + i;
            boolean used = index < shown.size();
            cells.get(i).visible = used;
            if (used) {
                cells.get(i).setTooltip(Tooltip.create(shown.get(index).stack().getHoverName()));
            }
        }
    }

    private void add(ItemStack stack, int slot, String wanted) {
        if (stack.isEmpty())
            return;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        if (name.contains(wanted) || id.contains(wanted)) {
            shown.add(new Entry(stack, slot, id));
        }
    }

    private void choose(int cell) {
        int index = page * SIZE + cell;
        if (index >= shown.size())
            return;
        Entry entry = shown.get(index);
        ClientPlayNetworking.send(new EditPayload(action, entry.slot(), entry.id()));
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics,
            int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        int left = width / 2 - 90;
        graphics.centeredText(font, action == 0 ? "Choose a reward" : "Choose the cost item",
                width / 2, 6, 0xFFFFDD00);

        for (int i = 0; i < SIZE; i++) {
            int index = page * SIZE + i;
            if (index >= shown.size())
                break;
            int x = left + (i % COLUMNS) * 20 + 2;
            int y = 46 + (i / COLUMNS) * 20 + 2;
            graphics.item(shown.get(index).stack(), x, y);
            graphics.itemDecorations(font, shown.get(index).stack(), x, y);
        }
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}