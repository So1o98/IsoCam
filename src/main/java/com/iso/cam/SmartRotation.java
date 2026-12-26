package com.iso.cam;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Swings the camera to a clear side when a hill is in the way. */
public final class SmartRotation {
    /** Ticks (20 per second) the player must be covered before the camera turns. */
    private static final int DELAY = 8;
    private static final int WAIT_AFTER_TURN = 40;
    private static final int WAIT_AFTER_MANUAL_TURN = 100;
    /** Try one turn either way first, then the opposite side. */
    private static final int[] TURNS = {1, -1, 2};

    private static boolean on = true;
    private static int covered;
    private static int cooldown;

    private SmartRotation() {}

    public static void toggle() {
        on = !on;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(
                    Component.translatable(on ? "message.isocam.smart_on" : "message.isocam.smart_off"), true);
        }
    }

    /** The player turned the camera themselves, so leave it alone for a while. */
    static void pause() {
        covered = 0;
        cooldown = WAIT_AFTER_MANUAL_TURN;
    }

    /** Returns true while a turn is about to happen. */
    static boolean tick(Minecraft mc, ClientLevel level, LocalPlayer player) {
        if (cooldown > 0) cooldown--;
        // Never turn while the player is clicking, or the cursor would slip off its target.
        boolean busy = mc.screen != null || player.isUsingItem()
                || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
        if (!on || busy || cooldown > 0
                || IsoCutaway.cover(level, player, IsoCamera.towardsCamera()) != IsoCutaway.Cover.GROUND
                || IsoCutaway.rockAbove(level, player) > 0) { // turning doesn't help under a roof
            covered = 0;
            return false;
        }
        for (int turn : TURNS) {
            if (IsoCutaway.cover(level, player, IsoCamera.towardsCamera(turn)) == IsoCutaway.Cover.NONE) {
                if (++covered >= DELAY) {
                    IsoCamera.autoRotate(turn, player.input);
                    covered = 0;
                    cooldown = WAIT_AFTER_TURN;
                }
                return true;
            }
        }
        covered = 0;
        return false; // hills on every side: the hole takes over
    }
}
