package com.iso.cam;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Hides roofs and rock above the player so you can see indoors and in caves. */
public final class IsoCutaway {
    private enum Mode { AUTO, ON, OFF }

    /** The hidden area: these chunks, from cutY upwards. */
    private record Region(int minX, int minZ, int maxX, int maxZ, int cutY) {
        boolean hasChunk(int cx, int cz) {
            return cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ;
        }
    }

    private static final int CHUNK_RADIUS = 5;

    // volatile because Minecraft builds chunk graphics on other threads.
    private static volatile Region region;

    private static Mode mode = Mode.AUTO;
    private static int height = 2;
    private static int feetY;
    private static int roofTimer;
    private static ClientLevel lastLevel;

    private IsoCutaway() {}

    public static boolean isCutting() { return region != null; }

    public static boolean isHidden(BlockPos pos) {
        Region r = region;
        return r != null && pos.getY() >= r.cutY && r.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public static void nextMode() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        say("message.isocam.cutaway." + mode.name().toLowerCase(java.util.Locale.ROOT));
    }

    public static void changeHeight(int by) {
        height = Mth.clamp(height + by, 1, 12);
        say("message.isocam.cut_height", height);
    }

    private static void say(String key, Object... args) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.translatable(key, args), true);
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != lastLevel) {
            // New world or dimension: everything is redrawn anyway.
            lastLevel = level;
            region = null;
            roofTimer = 0;
            if (mc.player != null) feetY = Mth.floor(mc.player.getY() + 0.01);
        }
        if (level == null || mc.player == null) return;

        Region next = null;
        if (IsoCamera.isActive() && wantsCut(level, mc.player)) {
            int cx = mc.player.chunkPosition().x;
            int cz = mc.player.chunkPosition().z;
            next = new Region(cx - CHUNK_RADIUS, cz - CHUNK_RADIUS, cx + CHUNK_RADIUS, cz + CHUNK_RADIUS,
                    feetY + height);
        }
        setRegion(mc, level, next);
    }

    private static boolean wantsCut(ClientLevel level, LocalPlayer player) {
        // Don't redraw the world every time the player jumps.
        int y = Mth.floor(player.getY() + 0.01);
        if (player.onGround() || player.isInWater() || player.onClimbable() || Math.abs(y - feetY) >= 3) feetY = y;

        if (hasRoof(level, player)) roofTimer = 10;
        else if (roofTimer > 0) roofTimer--;

        return mode == Mode.ON || (mode == Mode.AUTO && roofTimer > 0);
    }

    private static boolean hasRoof(ClientLevel level, LocalPlayer player) {
        int x = player.getBlockX();
        int z = player.getBlockZ();
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(player.getEyeY()) + 1; y < top; y++) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)
                    && !state.getCollisionShape(level, pos).isEmpty()) return true;
        }
        return false;
    }

    private static void setRegion(Minecraft mc, ClientLevel level, Region next) {
        Region old = region;
        if (java.util.Objects.equals(old, next)) return;
        region = next;
        if (old != null) {
            for (int cx = old.minX; cx <= old.maxX; cx++)
                for (int cz = old.minZ; cz <= old.maxZ; cz++) redraw(mc, level, old, next, cx, cz);
        }
        if (next != null) {
            for (int cx = next.minX; cx <= next.maxX; cx++)
                for (int cz = next.minZ; cz <= next.maxZ; cz++)
                    if (old == null || !old.hasChunk(cx, cz)) redraw(mc, level, old, next, cx, cz);
        }
    }

    /** Asks Minecraft to rebuild only the 16x16x16 sections whose look has changed. */
    private static void redraw(Minecraft mc, ClientLevel level, Region old, Region next, int cx, int cz) {
        int a = old != null && old.hasChunk(cx, cz) ? old.cutY : Integer.MAX_VALUE;
        int b = next != null && next.hasChunk(cx, cz) ? next.cutY : Integer.MAX_VALUE;
        if (a == b) return;
        int low = Math.max(level.getMinSection(), (Math.min(a, b) - 1) >> 4);
        int high = Math.min(level.getMaxSection() - 1, Math.max(a, b) >> 4);
        var chunk = level.getChunk(cx, cz);
        for (int sy = low; sy <= high; sy++) {
            if (!chunk.getSection(level.getSectionIndexFromSectionY(sy)).hasOnlyAir()) {
                mc.levelRenderer.setSectionDirty(cx, sy, cz);
            }
        }
    }
}
