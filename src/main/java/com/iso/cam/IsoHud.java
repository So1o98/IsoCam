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

        if (EdgeGuard.isHolding()) renderEdgeIcon(graphics);

        // Cursor: green = in reach, white = too far away.
        int cx = (int) IsoCamera.guiCursorX();
        int cy = (int) IsoCamera.guiCursorY();
        int colour = IsoCamera.inReach() || hovered >= 0 ? 0xFF55FF55 : 0xFFFFFFFF;
        graphics.fill(cx - 5, cy - 1, cx + 6, cy + 2, 0xFF000000);
        graphics.fill(cx - 1, cy - 5, cx + 2, cy + 6, 0xFF000000);
        graphics.fill(cx - 4, cy, cx + 5, cy + 1, colour);
        graphics.fill(cx, cy - 4, cx + 1, cy + 5, colour);
    }

    /** A ring above the player that empties as the countdown runs, with a down arrow (or ! for lava). */
    private static void renderEdgeIcon(GuiGraphics graphics) {
        int cx = IsoCamera.playerGuiX();
        int cy = IsoCamera.playerGuiY() - 32;
        boolean lava = EdgeGuard.isLavaAhead();
        double left = lava ? 1 : EdgeGuard.timeLeft();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dy = -10; dy <= 10; dy++) {
                double distance = Math.sqrt(dx * dx + dy * dy);
                if (distance > 10.3) continue;
                int colour = 0xB0000000;
                if (distance > 7 && distance < 9.5) {
                    // 0 at the top, going clockwise to 1
                    double turn = (Math.atan2(dx, -dy) / (2 * Math.PI) + 1) % 1;
                    if (turn >= 1 - left) colour = lava ? 0xFFFF5030 : 0xFFFFC83C;
                }
                graphics.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, colour);
            }
        }
        if (lava) {
            graphics.fill(cx - 1, cy - 5, cx + 1, cy + 2, 0xFFFF5030);
            graphics.fill(cx - 1, cy + 3, cx + 1, cy + 5, 0xFFFF5030);
        } else {
            graphics.fill(cx - 1, cy - 5, cx + 2, cy + 1, 0xFFFFFFFF);
            for (int i = 0; i < 4; i++) graphics.fill(cx - 3 + i, cy + 1 + i, cx + 4 - i, cy + 2 + i, 0xFFFFFFFF);
        }
    }
}
