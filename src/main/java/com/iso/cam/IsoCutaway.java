package com.iso.cam;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Lets you see the player when blocks are in the way.
 * Hole: a round tunnel from the camera to the player, used whenever the player is covered.
 * Slice: deep underground, hides everything above the player so the whole cave is visible.
 */
public final class IsoCutaway {
    /** What is between the player and the camera. */
    public enum Cover { NONE, GROUND, OTHER }

    private enum Mode { AUTO, HOLE_ONLY, OFF }

    /** Hides these chunks from cutY upwards. */
    private record Slice(int minX, int minZ, int maxX, int maxZ, int cutY) {
        boolean hasChunk(int cx, int cz) {
            return cx >= minX && cx <= maxX && cz >= minZ && cz <= maxZ;
        }

        boolean hides(int x, int y, int z) {
            return y >= cutY && hasChunk(x >> 4, z >> 4);
        }
    }

    /** Hides a tunnel starting at the player and running along dir, towards the camera. */
    private record Hole(Vec3 start, Vec3 dir, double radius, int floorY) {
        boolean hides(int x, int y, int z) {
            if (y < floorY) return false; // never remove the ground
            double dx = x + 0.5 - start.x, dy = y + 0.5 - start.y, dz = z + 0.5 - start.z;
            double along = dx * dir.x + dy * dir.y + dz * dir.z;
            if (along < 0.4 || along > HOLE_LENGTH) return false; // beside or behind the player
            return dx * dx + dy * dy + dz * dz - along * along < radius * radius;
        }
    }

    private static final int CHUNK_RADIUS = 6;
    private static final double HOLE_LENGTH = 100;
    /** This many natural blocks (stone, dirt, sand...) above your head counts as "in a cave". Buildings never do. */
    private static final int CAVE_DEPTH = 12;

    // volatile because Minecraft builds chunk graphics on other threads.
    private static volatile Slice slice;
    private static volatile Hole hole;

    private static Mode mode = Mode.AUTO;
    private static int sliceHeight = 2;
    private static double holeRadius = 3.5;
    private static int feetY;
    private static int caveTimer;
    private static int coveredTicks, holeTimer;
    private static ClientLevel lastLevel;

    private IsoCutaway() {}

    public static boolean isSlicing() { return slice != null; }
    public static int sliceHeight() { return sliceHeight; }

    public static boolean isSliced(BlockPos pos) {
        Slice s = slice;
        return s != null && s.hides(pos.getX(), pos.getY(), pos.getZ());
    }

    public static boolean isHidden(BlockPos pos) {
        Hole h = hole;
        return isSliced(pos) || (h != null && h.hides(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** Same, but doors and tall plants are always shown or hidden whole: the bottom half decides. */
    public static boolean isHidden(BlockPos pos, BlockState state) {
        if ((state.getBlock() instanceof DoorBlock || state.getBlock() instanceof DoublePlantBlock)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return isHidden(pos.below());
        }
        return isHidden(pos);
    }

    public static void nextMode() {
        mode = Mode.values()[(mode.ordinal() + 1) % Mode.values().length];
        say("message.isocam.mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    /** In a cave this moves the cut up or down; otherwise it resizes the hole. */
    public static void changeSize(int by) {
        if (isSlicing()) {
            sliceHeight = Mth.clamp(sliceHeight + by, 1, 12);
            say("message.isocam.cut_height", sliceHeight);
        } else {
            holeRadius = Mth.clamp(holeRadius + by * 0.5, 1.5, 8);
            say("message.isocam.hole_size", String.valueOf(holeRadius));
        }
    }

    private static void say(String key, Object... args) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.translatable(key, args), true);
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level != lastLevel) {
            // New world or dimension: everything is redrawn anyway.
            lastLevel = level;
            slice = null;
            hole = null;
            caveTimer = coveredTicks = holeTimer = 0;
            if (player != null) feetY = Mth.floor(player.getY() + 0.01);
        }
        if (level == null || player == null) return;

        // Don't redraw the world every time the player jumps.
        int y = Mth.floor(player.getY() + 0.01);
        if (player.onGround() || player.isInWater() || player.onClimbable() || Math.abs(y - feetY) >= 3) feetY = y;

        boolean turning = IsoCamera.isActive() && SmartRotation.tick(mc, level, player);
        boolean active = IsoCamera.isActive() && mode != Mode.OFF;
        setSlice(mc, level, active && mode == Mode.AUTO ? wantedSlice(level, player) : null);
        setHole(mc, level, active ? wantedHole(level, player, turning) : null);
    }

    // ---- Cave slice ----

    private static Slice wantedSlice(ClientLevel level, LocalPlayer player) {
        // Slightly easier to stay in cave mode than to enter it, so it doesn't flicker.
        if (naturalBlocksAbove(level, player) >= (caveTimer > 0 ? CAVE_DEPTH - 4 : CAVE_DEPTH)) caveTimer = 10;
        else if (caveTimer > 0) caveTimer--;
        if (caveTimer == 0) return null;
        int cx = player.chunkPosition().x;
        int cz = player.chunkPosition().z;
        return new Slice(cx - CHUNK_RADIUS, cz - CHUNK_RADIUS, cx + CHUNK_RADIUS, cz + CHUNK_RADIUS,
                feetY + sliceHeight);
    }

    /** Counts only natural ground, so standing in a tall building is not mistaken for a cave. */
    private static int naturalBlocksAbove(ClientLevel level, LocalPlayer player) {
        int x = player.getBlockX();
        int z = player.getBlockZ();
        int count = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > player.getEyeY(); y--) {
            if (isGround(level.getBlockState(pos.set(x, y, z)))) count++;
        }
        return count;
    }

    /** Distance from the player's head up to the highest solid block (trees don't count). */
    static int rockAbove(ClientLevel level, LocalPlayer player) {
        int x = player.getBlockX();
        int z = player.getBlockZ();
        int head = Mth.floor(player.getEyeY());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > head; y--) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)
                    && !state.getCollisionShape(level, pos).isEmpty()) return y - head;
        }
        return 0;
    }

    private static void setSlice(Minecraft mc, ClientLevel level, Slice next) {
        Slice old = slice;
        if (Objects.equals(old, next)) return;
        slice = next;
        if (old != null) {
            for (int cx = old.minX; cx <= old.maxX; cx++)
                for (int cz = old.minZ; cz <= old.maxZ; cz++) redrawColumn(mc, level, old, next, cx, cz);
        }
        if (next != null) {
            for (int cx = next.minX; cx <= next.maxX; cx++)
                for (int cz = next.minZ; cz <= next.maxZ; cz++)
                    if (old == null || !old.hasChunk(cx, cz)) redrawColumn(mc, level, old, next, cx, cz);
        }
    }

    private static void redrawColumn(Minecraft mc, ClientLevel level, Slice old, Slice next, int cx, int cz) {
        int a = old != null && old.hasChunk(cx, cz) ? old.cutY : Integer.MAX_VALUE;
        int b = next != null && next.hasChunk(cx, cz) ? next.cutY : Integer.MAX_VALUE;
        if (a == b) return;
        int low = Math.max(level.getMinSection(), (Math.min(a, b) - 1) >> 4);
        int high = Math.min(level.getMaxSection() - 1, Math.max(a, b) >> 4);
        for (int sy = low; sy <= high; sy++) redrawSection(mc, level, cx, sy, cz);
    }

    // ---- Pinhole ----

    private static Hole wantedHole(ClientLevel level, LocalPlayer player, boolean turning) {
        Vec3 dir = IsoCamera.towardsCamera();
        // If the camera is about to swing round to a clear side, don't bother with a hole.
        coveredTicks = !turning && cover(level, player, dir) != Cover.NONE ? coveredTicks + 1 : 0;
        if (coveredTicks >= 2) holeTimer = 15; // ignore things we only brush past
        else if (holeTimer > 0) holeTimer--;
        if (holeTimer == 0) return null;

        // Keep the old hole until the player has really moved, to save redrawing.
        Vec3 start = new Vec3(player.getX(), feetY + 1, player.getZ());
        Hole old = hole;
        if (old != null && old.floorY == feetY && old.radius == holeRadius && old.dir.equals(dir)
                && old.start.distanceToSqr(start) < 0.75 * 0.75) return old;
        return new Hole(start, dir, holeRadius, feetY);
    }

    /** Looks from the player's head and chest towards the camera and reports what is in the way. */
    static Cover cover(ClientLevel level, LocalPlayer player, Vec3 dir) {
        Cover head = coverFrom(level, player.getEyePosition(), dir);
        if (head == Cover.GROUND) return head;
        Cover chest = coverFrom(level, player.position().add(0, 1, 0), dir);
        return chest == Cover.NONE ? head : chest;
    }

    private static Cover coverFrom(ClientLevel level, Vec3 from, Vec3 dir) {
        Vec3 to = from.add(dir.scale(HOLE_LENGTH));
        boolean[] blocked = {false};
        return BlockGetter.<Cover, ClientLevel>traverseBlocks(from, to, level, (world, pos) -> {
            if (isSliced(pos)) return null;
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || !blocksView(state)) return null;
            if (state.getShape(world, pos).clip(from, to, pos) == null) return null;
            if (isGround(state)) return Cover.GROUND;
            blocked[0] = true; // keep looking, there may be a hill behind this
            return null;
        }, world -> blocked[0] ? Cover.OTHER : Cover.NONE);
    }

    /** Everything you can see counts (logs, leaves, tall grass...) except glass. */
    private static boolean blocksView(BlockState state) {
        return state.getRenderShape() != RenderShape.INVISIBLE
                && !(state.getBlock() instanceof TransparentBlock)
                && !(state.getBlock() instanceof IronBarsBlock);
    }

    private static boolean isGround(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.TERRACOTTA) || state.is(BlockTags.SNOW) || state.is(BlockTags.NYLIUM)
                || state.is(BlockTags.BASE_STONE_NETHER) || state.is(Blocks.GRAVEL);
    }

    private static void setHole(Minecraft mc, ClientLevel level, Hole next) {
        Hole old = hole;
        if (Objects.equals(old, next)) return;
        hole = next;
        LongOpenHashSet sections = new LongOpenHashSet();
        addSections(sections, old);
        addSections(sections, next);
        sections.forEach((long key) -> {
            int sy = SectionPos.y(key);
            if (sy >= level.getMinSection() && sy < level.getMaxSection()) {
                redrawSection(mc, level, SectionPos.x(key), sy, SectionPos.z(key));
            }
        });
    }

    /** Collects every 16x16x16 section the hole passes through. */
    private static void addSections(LongOpenHashSet out, Hole h) {
        if (h == null) return;
        double reach = h.radius + 4; // covers the 4-block steps below, plus neighbouring faces
        for (double t = 0; t <= HOLE_LENGTH; t += 4) {
            Vec3 p = h.start.add(h.dir.scale(t));
            for (int sx = section(p.x - reach); sx <= section(p.x + reach); sx++)
                for (int sy = section(p.y - reach); sy <= section(p.y + reach); sy++)
                    for (int sz = section(p.z - reach); sz <= section(p.z + reach); sz++)
                        out.add(SectionPos.asLong(sx, sy, sz));
        }
    }

    private static int section(double block) { return Mth.floor(block) >> 4; }

    private static void redrawSection(Minecraft mc, ClientLevel level, int sx, int sy, int sz) {
        if (!level.getChunk(sx, sz).getSection(level.getSectionIndexFromSectionY(sy)).hasOnlyAir()) {
            mc.levelRenderer.setSectionDirty(sx, sy, sz);
        }
    }
}
