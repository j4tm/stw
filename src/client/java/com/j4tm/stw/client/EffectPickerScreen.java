package com.j4tm.stw.client;

import com.j4tm.stw.EditPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Comparator;
import java.util.List;

public class EffectPickerScreen extends Screen {
    private static final int SIZE = 12;

    private final Screen parent;
    private int page = 0;

    public EffectPickerScreen(Screen parent) {
        super(Component.literal("Pick an effect"));
        this.parent = parent;
    }

    private Button button(Component label, String tip, int x, int y, int w, Runnable run) {
        return addRenderableWidget(Button.builder(label, b -> run.run())
                .tooltip(Tooltip.create(Component.literal(tip)))
                .bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        List<Identifier> effects = BuiltInRegistries.MOB_EFFECT.keySet().stream()
                .sorted(Comparator.comparing(Identifier::toString))
                .toList();
        int last = (effects.size() - 1) / SIZE;
        page = Math.max(0, Math.min(page, last));
        int cx = width / 2;

        for (int i = 0; i < SIZE && page * SIZE + i < effects.size(); i++) {
            Identifier id = effects.get(page * SIZE + i);
            Component name = BuiltInRegistries.MOB_EFFECT.get(id).orElseThrow()
                    .value().getDisplayName();
            button(name, "Add this effect (from " + id.getNamespace() + ")", cx - 154 + (i % 2) * 156, 24 + (i / 2) * 22, 152, () -> {
                ClientPlayNetworking.send(new EditPayload(14, -1, id.toString()));
                onClose();
            });
        }

        Button previous = button(Component.literal("< Page"), "Previous page", cx - 154, 164, 60, () -> {
            page--;
            rebuildWidgets();
        });
        button(Component.literal("Back"), "Return to the editor", cx - 40, 164, 80, this::onClose);
        Button next = button(Component.literal("Page >"), "Next page", cx + 94, 164, 60, () -> {
            page++;
            rebuildWidgets();
        });
        previous.active = page > 0;
        next.active = page < last;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics,
            int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        graphics.centeredText(font, "Choose an effect", width / 2, 8, 0xFFFFDD00);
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