package com.iso.cam;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Stops you walking off drops of 2 blocks or more, or into lava, and marks those edges in red. Keep walking to go over. */
public final class EdgeGuard {
    /** The biggest drop you can walk off. 1.5 means 1 block is fine and 2 blocks stops you. */
    private static final double MAX_DROP = 1.5;
    /** How long to keep walking into an edge before you go over it. 20 = 1 second. */
    private static final int HOLD_TICKS = 20;
    /** How far around the player edges are marked, in blocks. */
    private static final int RADIUS = 10;

    /** One marked edge: the side of the block at x, z whose top is at y. */
    private record Edge(int x, double y, int z, Direction side) {}

    private static boolean on = true;
    private static boolean jumped;
    private static int holdTicks;
    private static boolean pushing;
    private static boolean lavaAhead;
    private static boolean crossing;
    private static boolean leftGround;
    private static int crossingTicks;
    private static List<Edge> edges = List.of();
    private static int timer;

    private EdgeGuard() {}

    public static void toggle() {
        on = !on;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(
                    Component.translatable(on ? "message.isocam.edge_on" : "message.isocam.edge_off"), true);
        }
    }

    // ---- Stopping at the edge ----

    /** Shortens this tick's movement so it doesn't carry the player over a dangerous edge. */
    public static Vec3 limit(LocalPlayer player, Vec3 move) {
        if (!on || !IsoCamera.isActive()) return move;

        // A jump is a deliberate choice, so leave the player alone until they land.
        if (player.input.jumping) jumped = true;
        else if (player.onGround()) jumped = false;

        if (crossing) {
            // Stay out of the way until they have gone over and landed, or changed their mind.
            if (!player.onGround()) leftGround = true;
            else if (leftGround || ++crossingTicks > 15 || wish(player) == Vec3.ZERO) crossing = false;
            if (crossing) return move;
        }

        if (jumped || move.y > 0 || player.getAbilities().flying || player.isFallFlying() || player.noPhysics
                || player.isInWater() || player.isInLava() || player.onClimbable()) return move;

        // Between steps on a slope, measure from the ground below rather than from the feet.
        double toGround = player.onGround() ? 0 : distanceToGround(player);
        // Already falling somewhere dangerous: steering might still save them, so don't interfere.
        if (toGround < 0) return move;
        double left = toGround + MAX_DROP;
        if (isDanger(player, 0, 0, left)) return move;

        double x = move.x;
        double z = move.z;
        while (x != 0 && isDanger(player, x, 0, left)) x = shrink(x);
        while (z != 0 && isDanger(player, 0, z, left)) z = shrink(z);
        while (x != 0 && z != 0 && isDanger(player, x, z, left)) {
            x = shrink(x);
            z = shrink(z);
        }
        boolean blockedX = x != move.x;
        boolean blockedZ = z != move.z;
        if (!blockedX && !blockedZ) return move;

        // Are they walking into the edge, or just drifting along it?
        Vec3 wish = wish(player);
        boolean intoX = blockedX && wish.x * move.x > 0 && Math.abs(wish.x) > 0.3;
        boolean intoZ = blockedZ && wish.z * move.z > 0 && Math.abs(wish.z) > 0.3;
        if (!intoX && !intoZ) return new Vec3(x, move.y, z);

        pushing = true;
        lavaAhead = isLavaAhead(player, wish);
        if (!lavaAhead && ++holdTicks >= HOLD_TICKS) {
            crossing = true;
            leftGround = false;
            crossingTicks = 0;
            holdTicks = 0;
            pushing = false;
            return move;
        }
        // Stand still at the line instead of sliding along it.
        return new Vec3(blockedX ? x : 0, move.y, blockedZ ? z : 0);
    }

    /** The direction the movement keys are asking for, length 1, or Vec3.ZERO if none are held. */
    private static Vec3 wish(LocalPlayer player) {
        double left = player.input.leftImpulse;
        double forward = player.input.forwardImpulse;
        if (left * left + forward * forward < 0.0001) return Vec3.ZERO;
        double yaw = Math.toRadians(player.getYRot());
        return new Vec3(left * Math.cos(yaw) - forward * Math.sin(yaw), 0,
                forward * Math.cos(yaw) + left * Math.sin(yaw)).normalize();
    }

    /** Is lava the first thing below the spot just past the edge? */
    private static boolean isLavaAhead(LocalPlayer player, Vec3 wish) {
        Level level = player.level();
        int x = Mth.floor(player.getX() + wish.x * 0.8);
        int z = Mth.floor(player.getZ() + wish.z * 0.8);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(player.getY() + 0.01); y >= level.getMinBuildHeight(); y--) {
            pos.set(x, y, z);
            if (level.getFluidState(pos).is(FluidTags.LAVA)) return true;
            if (!level.getFluidState(pos).isEmpty()) return false;
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return false;
        }
        return false;
    }

    /** For the icon: true while the player is held at an edge. */
    public static boolean isHolding() { return holdTicks > 0 || lavaAhead; }
    public static boolean isLavaAhead() { return lavaAhead; }
    /** 1 when the countdown starts, 0 when the player goes over. */
    public static float timeLeft() { return 1F - holdTicks / (float) HOLD_TICKS; }

    private static double shrink(double d) {
        return Math.abs(d) <= 0.05 ? 0 : d - Math.signum(d) * 0.05;
    }

    /** How far below the feet the ground is, or -1 if it is further than a normal step. */
    private static double distanceToGround(LocalPlayer player) {
        for (double depth = 0.25; depth <= MAX_DROP; depth += 0.25) {
            if (!player.level().noCollision(player, below(player.getBoundingBox(), depth))) return depth;
        }
        return -1;
    }

    private static boolean isDanger(LocalPlayer player, double dx, double dz, double safe) {
        Level level = player.level();
        AABB feet = player.getBoundingBox().move(dx, 0, dz);
        if (touchesLava(level, new AABB(feet.minX, feet.minY, feet.minZ, feet.maxX, feet.minY + 0.5, feet.maxZ))) {
            return true;
        }
        // Walking into a wall or up a step: we won't end up over the drop.
        if (!level.noCollision(player, feet.deflate(0.001))) return false;
        // Still standing on something?
        if (!level.noCollision(player, below(feet, 0.01))) return false;

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x = Mth.floor((feet.minX + feet.maxX) / 2);
        int z = Mth.floor((feet.minZ + feet.maxZ) / 2);
        if (level.getBlockState(pos.set(x, Mth.floor(feet.minY - 0.5), z)).is(BlockTags.CLIMBABLE)) return false;

        // Go down a little at a time until we meet ground, water or lava.
        for (double depth = 0.5; ; depth += 0.5) {
            boolean last = depth >= safe;
            AABB box = below(feet, last ? safe + 0.00001 : depth);
            if (touchesLava(level, box)) return true;
            if (!level.noCollision(player, box)) return false;
            if (last) return !landsInWater(level, x, Mth.floor(feet.minY), z);
        }
    }

    private static AABB below(AABB feet, double depth) {
        return new AABB(feet.minX, feet.minY - depth, feet.minZ, feet.maxX, feet.minY, feet.maxZ);
    }

    private static boolean touchesLava(Level level, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(
                Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY - 0.00001), Mth.floor(box.maxZ))) {
            if (level.getFluidState(pos).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    /** Water at least two blocks deep is a safe landing. */
    private static boolean landsInWater(Level level, int x, int fromY, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = fromY; y >= level.getMinBuildHeight(); y--) {
            pos.set(x, y, z);
            if (level.getFluidState(pos).is(FluidTags.WATER)) {
                return level.getFluidState(pos.set(x, y - 1, z)).is(FluidTags.WATER);
            }
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return false;
        }
        return false;
    }

    // ---- Marking edges in red ----

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        // Letting go of the key (or turning away) resets the countdown.
        if (!pushing) {
            holdTicks = 0;
            lavaAhead = false;
        }
        pushing = false;
        if (!on || !IsoCamera.isActive() || player == null || player.getAbilities().flying) {
            edges = List.of();
            timer = 0;
            return;
        }
        if (timer-- > 0) return;
        timer = 4;

        Level level = player.level();
        int safe = Mth.floor(MAX_DROP);
        int feet = Mth.floor(player.getY() + 0.01);
        List<Edge> found = new ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
                int x = player.getBlockX() + dx;
                int z = player.getBlockZ() + dz;
                // Find the floor in this column near the player's own level.
                for (int y = feet + 2; y >= feet - 4; y--) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    var shape = state.getCollisionShape(level, pos);
                    if (shape.isEmpty() || IsoCutaway.isHidden(pos)) continue;
                    if (!isOpen(level, pos.set(x, y + 1, z)) || !isOpen(level, pos.set(x, y + 2, z))) continue;
                    double top = y + Math.min(1, shape.max(Direction.Axis.Y));
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        if (isDrop(level, x + side.getStepX(), y, z + side.getStepZ(), safe)) {
                            found.add(new Edge(x, top, z, side));
                        }
                    }
                    break;
                }
            }
        }
        edges = found;
    }

    private static boolean isOpen(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Would stepping from floor block level y into this column hurt? */
    private static boolean isDrop(Level level, int x, int y, int z, int safe) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int py = y + 2; py >= y - safe; py--) {
            pos.set(x, py, z);
            if (level.getFluidState(pos).is(FluidTags.LAVA)) return true;
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.CLIMBABLE) || !state.getCollisionShape(level, pos).isEmpty()) return false;
        }
        return !landsInWater(level, x, y, z);
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || edges.isEmpty()
                || !IsoCamera.isActive()) return;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer buffer = buffers.getBuffer(RenderType.debugQuads());
        poseStack.pushPose();
        PoseStack.Pose pose = poseStack.last();
        for (Edge edge : edges) {
            float x0 = (float) (edge.x - camera.x), x1 = x0 + 1;
            float z0 = (float) (edge.z - camera.z), z1 = z0 + 1;
            float y = (float) (edge.y - camera.y) + 0.02F;
            switch (edge.side) {
                case WEST -> x1 = x0 + 0.2F;
                case EAST -> x0 = x1 - 0.2F;
                case NORTH -> z1 = z0 + 0.2F;
                default -> z0 = z1 - 0.2F;
            }
            buffer.addVertex(pose, x0, y, z0).setColor(255, 50, 40, 170);
            buffer.addVertex(pose, x0, y, z1).setColor(255, 50, 40, 170);
            buffer.addVertex(pose, x1, y, z1).setColor(255, 50, 40, 170);
            buffer.addVertex(pose, x1, y, z0).setColor(255, 50, 40, 170);
        }
        poseStack.popPose();
        buffers.endBatch(RenderType.debugQuads());
    }
}
