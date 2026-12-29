package com.j4tm.stw.client;

import com.j4tm.stw.Config;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

public class Icons {
    public static void draw(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            var effect = Config.effect(data.copyTag().getStringOr("stw_effect", ""));
            if (effect.isPresent()) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED,
                        Hud.getMobEffectSprite(effect.get()), x, y, 16, 16);
                return;
            }
        }
        graphics.item(stack, x, y);
    }
}