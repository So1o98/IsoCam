package com.iso.cam;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public final class IsoHud {
    private IsoHud() {}

    public static void render(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (!IsoCamera.isActive() || mc.options.hideGui || mc.screen != null) return;

        int hovered = QuickAccess.hovered();
        int x = QuickAccess.LEFT;
        int y = QuickAccess.top();
        for (int i = 0; i < QuickAccess.stations().size(); i++) {
            var station = QuickAccess.stations().get(i);
            graphics.fill(x, y, x + 20, y + 20, i == hovered ? 0xC0FFFFFF : 0x90000000);
            graphics.renderItem(station.icon(), x + 2, y + 2);
            if (i == hovered) {
                graphics.drawString(mc.font, station.icon().getHoverName(), x + 25, y + 6, 0xFFFFFFFF);
            }
            y += QuickAccess.SLOT;
        }

        // Cursor: green = in reach, white = too far away.
        int cx = (int) IsoCamera.guiCursorX();
        int cy = (int) IsoCamera.guiCursorY();
        int colour = IsoCamera.inReach() || hovered >= 0 ? 0xFF55FF55 : 0xFFFFFFFF;
        graphics.fill(cx - 5, cy - 1, cx + 6, cy + 2, 0xFF000000);
        graphics.fill(cx - 1, cy - 5, cx + 2, cy + 6, 0xFF000000);
        graphics.fill(cx - 4, cy, cx + 5, cy + 1, colour);
        graphics.fill(cx, cy - 4, cx + 1, cy + 5, colour);
    }
}
