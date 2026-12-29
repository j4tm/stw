package com.j4tm.stw.client;

import com.j4tm.stw.EditPayload;
import com.j4tm.stw.EditorPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public class EditorScreen extends Screen {
    private static final int ROWS = 5;
    private static int page = 0;
    private final EditorPayload data;

    public EditorScreen(EditorPayload data) {
        super(Component.literal("STW Editor"));
        this.data = data;
    }

    private int pages() {
        return (data.stacks().size() + ROWS - 1) / ROWS;
    }

    private Button button(String label, String tip, int x, int y, int w, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .tooltip(Tooltip.create(Component.literal(tip)))
                .bounds(x, y, w, 20).build());
    }

    private void send(int action, int index) {
        ClientPlayNetworking.send(new EditPayload(action, index, ""));
    }

    private void pick(int action) {
        Minecraft.getInstance().setScreenAndShow(new ItemPickerScreen(this, action));
    }

    private void turn(int by) {
        page = Math.max(0, Math.min(pages() - 1, page + by));
        rebuildWidgets();
    }

    @Override
    protected void init() {
        page = Math.max(0, Math.min(page, pages() - 1));
        int cx = width / 2;

        for (int row = 0; row < ROWS; row++) {
            int index = page * ROWS + row;
            if (index >= data.stacks().size())
                break;
            int y = 24 + row * 22;
            if (data.effects().get(index)) {
                button("Lv", "Change the effect level (1 to 3)", cx + 9, y, 24, () -> send(15, index));
            }
            button("-1", "One item fewer, or 10 seconds shorter", cx + 35, y, 22, () -> send(2, index));
            button("+1", "One item more, or 10 seconds longer", cx + 59, y, 22, () -> send(3, index));
            button("-%", "Lower the chance", cx + 83, y, 22, () -> send(4, index));
            button("+%", "Raise the chance", cx + 107, y, 22, () -> send(5, index));
            button("§c§lX", "Delete this reward", cx + 133, y, 20, () -> send(1, index));
        }

        button("< Page", "Previous page", cx - 154, 136, 60, () -> turn(-1))
                .active = page > 0;
        button("Add item", "Add an item reward", cx - 90, 136, 88, () -> pick(0));
        button("Add effect", "Add a timed effect reward", cx + 2, 136, 88,
                () -> Minecraft.getInstance().setScreenAndShow(new EffectPickerScreen(this)));
        button("Page >", "Next page", cx + 94, 136, 60, () -> turn(1))
                .active = page < pages() - 1;

        button("Cost -1", "Lower the price (0 is free)", cx - 154, 158, 60, () -> send(7, 0));
        button("Cost +1", "Raise the price", cx - 90, 158, 60, () -> send(8, 0));
        button("Choose cost item", "Pick what players pay with", cx - 26, 158, 180, () -> pick(6));

        button("Time -", "Shorten the cooldown", cx - 154, 180, 60, () -> send(9, 0));
        button("Time +", "Lengthen the cooldown", cx - 90, 180, 60, () -> send(10, 0));
        button("Restore defaults", "Replace this wheel's rewards. Press Save to apply.",
                cx - 26, 180, 180, () -> send(11, 0));

        button("Save", "Apply your changes", cx - 60, 204, 88, () -> send(12, 0)).active = data.unsaved();
        button("Discard", "Undo all unsaved changes", cx + 32, 204, 88, () -> send(13, 0)).active = data.unsaved();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics,
            int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        int cx = width / 2;
        int total = data.weights().stream().mapToInt(Integer::intValue).sum();

        String time = data.minutes() == 0 ? "none"
                : data.minutes() % 60 == 0
                        ? data.minutes() / 60 + "h"
                        : data.minutes() + "m";
        String cost = data.costAmount() == 0 ? "free"
                : data.costAmount() + " x " + data.cost().getHoverName().getString();
        graphics.centeredText(font, "Wheel: " + data.wheel() + "  |  Cost: " + cost
                + "  |  Cooldown: " + time, cx, 8, 0xFFFFDD00);

        for (int row = 0; row < ROWS; row++) {
            int index = page * ROWS + row;
            if (index >= data.stacks().size())
                break;
            int y = 24 + row * 22;
            ItemStack stack = data.stacks().get(index);
            String name = stack.getHoverName().getString();
            boolean effect = data.effects().get(index);
            int limit = effect ? 20 : 14;
            if (name.length() > limit)
                name = name.substring(0, limit - 1) + "…";

            Icons.draw(graphics, stack, cx - 154, y + 2);
            graphics.text(font, effect ? name : stack.getCount() + "x " + name, cx - 134, y + 1, 0xFFFFFFFF);
            graphics.text(font, String.format("chance %.1f%%",
                    100.0 * data.weights().get(index) / total), cx - 134, y + 11, 0xFFAAAAAA);
        }

        if (data.unsaved()) {
            graphics.text(font, "Unsaved changes", cx - 154, 210, 0xFFFF5555);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}