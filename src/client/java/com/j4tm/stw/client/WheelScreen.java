package com.j4tm.stw.client;

import com.j4tm.stw.STW;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class WheelScreen extends Screen {
    private static final long SPIN_MS = 4000;
    private static final long CLOSE_MS = 3000;
    private static final SoundEvent TICK = SoundEvent.createVariableRangeEvent(STW.id("wheel_tick"));
    private static final SoundEvent WIN = SoundEvent.createVariableRangeEvent(STW.id("wheel_win"));
    private final List<ItemStack> rewards;
    private final int winner;
    private final long start = System.currentTimeMillis();
    private int lastSlot = 0;
    private long lastTick = 0;
    private boolean winPlayed = false;

    public WheelScreen(List<ItemStack> rewards, int winner) {
        super(Component.literal("Spin The Wheel"));
        this.rewards = rewards;
        this.winner = winner;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics,
            int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);

        int cx = width / 2;
        int cy = height / 2;
        int slots = rewards.size();
        double step = 2 * Math.PI / slots;

        double t = Math.min(1.0, (System.currentTimeMillis() - start) / (double) SPIN_MS);
        double eased = 1 - Math.pow(1 - t, 3);
        double turn = eased * (5 * 2 * Math.PI - winner * step);

        int slot = (int) ((turn + step / 2) / step);
        long now = System.currentTimeMillis();
        if (slot != lastSlot && now - lastTick >= 40) {
            play(TICK);
            lastSlot = slot;
            lastTick = now;
        }
        if (t >= 1 && !winPlayed) {
            play(WIN);
            winPlayed = true;
        }

        graphics.centeredText(font, "▼", cx, cy - 82, 0xFFFFDD00);

        for (int i = 0; i < slots; i++) {
            double angle = i * step + turn - Math.PI / 2;
            int x = cx + (int) (Math.cos(angle) * 60) - 8;
            int y = cy + (int) (Math.sin(angle) * 60) - 8;
            ItemStack stack = rewards.get(i);

            graphics.fill(x - 3, y - 3, x + 19, y + 19, 0xAA000000);
            Icons.draw(graphics, stack, x, y);
            graphics.itemDecorations(font, stack, x, y);
        }

        if (t >= 1) {
            ItemStack prize = rewards.get(winner);
            String count = prize.getCount() > 1 ? prize.getCount() + " x " : "";
            graphics.centeredText(font, "You won " + count
                    + prize.getHoverName().getString() + "!", cx, cy + 85, 0xFFFFAA00); // gold

            long left = SPIN_MS + CLOSE_MS - (System.currentTimeMillis() - start);
            long seconds = Math.max(1, (left + 999) / 1000);
            graphics.centeredText(font, "Closing in " + seconds + "...",
                    cx, cy + 98, 0xFFAAAAAA);
        }
    }

    @Override
    public void tick() {
        if (System.currentTimeMillis() - start >= SPIN_MS + CLOSE_MS) {
            onClose();
        }
    }

    private void play(SoundEvent sound) {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(sound, 1.0F, 0.25F));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}