package com.iso.cam;

import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;

public final class IsoCamera {
    // ---- Things you can change ----
    /** Downward tilt in degrees. Smaller = flatter, bigger = more from above. */
    private static final float START_PITCH = 27F, MIN_PITCH = 20F, MAX_PITCH = 60F;
    /** Zoom = blocks from the middle of the screen to the top. Smaller is closer. */
    private static final float MIN_ZOOM = 4F, MAX_ZOOM = 24F, START_ZOOM = 9F;
    /** How far the view leans towards the cursor. 0 = never moves. */
    private static final float CURSOR_PAN = 0.2F;
    // -------------------------------

    private static final float RAY_LENGTH = 200F;

    private static boolean enabled;
    private static int quarterTurns;
    private static float yaw = 45F;
    private static float pitch = START_PITCH, targetPitch = START_PITCH;
    private static float zoom = START_ZOOM, targetZoom = START_ZOOM;
    private static float panX, panY;
    private static float eyeHeight = 1.62F;
    private static double cursorX, cursorY;
    private static long lastFrame;
    private static boolean inReach;
    private static int heldKeys;
    private static float heldYaw;
    private static double smoothY;

    private IsoCamera() {}

    public static boolean isActive() {
        Minecraft mc = Minecraft.getInstance();
        return enabled && mc.level != null && mc.player != null && mc.getCameraEntity() == mc.player;
    }

    public static float yaw() { return yaw; }
    public static float pitch() { return pitch; }

    /** Direction from the player towards the camera, once any rotation has finished. */
    public static Vec3 towardsCamera() {
        return towardsCamera(0);
    }

    /** The same, as if the view had been rotated by this many quarter turns. */
    public static Vec3 towardsCamera(int extraTurns) {
        return Vec3.directionFromRotation(targetPitch, 45F + 90F * (quarterTurns + extraTurns)).scale(-1);
    }
    public static boolean inReach() { return inReach; }

    public static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        enabled = !enabled;
        if (enabled) {
            cursorX = mc.getWindow().getScreenWidth() / 2.0;
            cursorY = mc.getWindow().getScreenHeight() / 2.0;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            if (mc.player != null) {
                String version = ModList.get().getModContainerById(IsoCamMod.MOD_ID)
                        .map(mod -> mod.getModInfo().getVersion().toString()).orElse("?");
                mc.player.displayClientMessage(Component.translatable("message.isocam.enabled", version), true);
            }
        } else {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.smartCull = true;
        }
    }

    public static void rotate(int quarters) {
        quarterTurns += quarters;
        heldKeys = 0;
        SmartRotation.pause();
    }

    /** Rotates by itself. Keys already held keep walking the same way until they change. */
    static void autoRotate(int quarters, Input input) {
        int keys = keysDown(input);
        if (heldKeys == 0) heldYaw = 45F + 90F * quarterTurns;
        heldKeys = keys;
        quarterTurns += quarters;
    }

    private static int keysDown(Input input) {
        return (input.up ? 1 : 0) | (input.down ? 2 : 0) | (input.left ? 4 : 0) | (input.right ? 8 : 0);
    }

    /** The direction that W walks in. */
    public static float walkYaw(Input input) {
        if (heldKeys != 0 && keysDown(input) != heldKeys) heldKeys = 0;
        return heldKeys != 0 ? heldYaw : yaw;
    }

    public static void tilt(int degrees) {
        targetPitch = Mth.clamp(targetPitch + degrees, MIN_PITCH, MAX_PITCH);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.isocam.tilt", Math.round(targetPitch)), true);
        }
    }

    public static void zoom(double scroll) {
        targetZoom = Mth.clamp(targetZoom * (float) Math.pow(0.88, scroll), MIN_ZOOM, MAX_ZOOM);
    }

    public static void tick() {
        if (!isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        mc.smartCull = false;
        if (mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    // ---- Cursor ----

    public static void moveCursor(double dx, double dy) {
        var window = Minecraft.getInstance().getWindow();
        cursorX = Mth.clamp(cursorX + dx, 0, Math.max(0, window.getScreenWidth() - 1));
        cursorY = Mth.clamp(cursorY + dy, 0, Math.max(0, window.getScreenHeight() - 1));
    }

    public static double guiCursorX() {
        var window = Minecraft.getInstance().getWindow();
        return cursorX * window.getGuiScaledWidth() / Math.max(1, window.getScreenWidth());
    }

    public static double guiCursorY() {
        var window = Minecraft.getInstance().getWindow();
        return cursorY * window.getGuiScaledHeight() / Math.max(1, window.getScreenHeight());
    }

    /** Cursor position from -1 (left) to 1 (right). */
    private static float cursorNdcX() {
        return (float) (cursorX / Math.max(1, Minecraft.getInstance().getWindow().getScreenWidth()) * 2 - 1);
    }

    /** Cursor position from -1 (bottom) to 1 (top). */
    private static float cursorNdcY() {
        return (float) (1 - cursorY / Math.max(1, Minecraft.getInstance().getWindow().getScreenHeight()) * 2);
    }

    // ---- Camera ----

    /** Called once per frame: smooths rotation, zoom and panning. */
    public static void updateFrame(Entity entity, double entityY) {
        long now = Util.getMillis();
        float seconds = Math.min(0.1F, (now - lastFrame) / 1000F);
        lastFrame = now;
        float fast = 1F - (float) Math.exp(-12F * seconds);
        float slow = 1F - (float) Math.exp(-5F * seconds);

        yaw += (45F + 90F * quarterTurns - yaw) * fast;
        pitch += (targetPitch - pitch) * fast;
        zoom += (targetZoom - zoom) * fast;
        // Glide up steps instead of snapping, but don't lag behind teleports or long falls.
        if (Math.abs(entityY - smoothY) > 3) smoothY = entityY;
        smoothY += (entityY - smoothY) * fast;
        eyeHeight += (entity.getEyeHeight() - eyeHeight) * fast;
        panX += (cursorNdcX() * halfWidth() * CURSOR_PAN - panX) * slow;
        panY += (cursorNdcY() * zoom * CURSOR_PAN - panY) * slow;
    }

    /** Where the player's head is on screen. */
    public static int playerGuiX() {
        return Math.round(Minecraft.getInstance().getWindow().getGuiScaledWidth() * (1 - panX / halfWidth()) / 2);
    }

    public static int playerGuiY() {
        return Math.round(Minecraft.getInstance().getWindow().getGuiScaledHeight() * (1 + panY / zoom) / 2);
    }

    public static double cameraY() { return smoothY + eyeHeight; }

    private static float halfWidth() {
        var window = Minecraft.getInstance().getWindow();
        return zoom * window.getWidth() / Math.max(1, window.getHeight());
    }

    /** Flat projection: far things are not drawn smaller. This is what makes it isometric. */
    public static Matrix4f projection() {
        float w = halfWidth();
        float near = -RAY_LENGTH;
        if (IsoCutaway.isSlicing()) {
            // Also drop distant hills between us and the camera, but keep all the floor that is on screen.
            double angle = Math.toRadians(pitch);
            double h = IsoCutaway.sliceHeight();
            double bottom = zoom * (1 + CURSOR_PAN) + h * Math.cos(angle);
            near = (float) -(bottom / Math.tan(angle) + h * Math.sin(angle) + 6);
        }
        return new Matrix4f().setOrtho(panX - w, panX + w, panY - zoom, panY + zoom, near, 400F);
    }

    // ---- Finding what is under the cursor ----

    public static void pick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) return;

        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 look = new Vec3(camera.getLookVector());
        Vec3 up = new Vec3(camera.getUpVector());
        Vec3 left = new Vec3(camera.getLeftVector());
        Vec3 origin = camera.getPosition()
                .add(left.scale(-(cursorNdcX() * halfWidth() + panX)))
                .add(up.scale(cursorNdcY() * zoom + panY));
        Vec3 from = origin.subtract(look.scale(RAY_LENGTH));
        Vec3 to = origin.add(look.scale(RAY_LENGTH));

        BlockHitResult block = clipVisible(level, player, from, to);
        boolean hitBlock = block.getType() == HitResult.Type.BLOCK;

        Vec3 aim;
        if (hitBlock) {
            aim = block.getLocation();
        } else {
            // Nothing there: aim at an imaginary floor level with the player's feet.
            double t = Math.abs(look.y) < 0.01 ? 0 : (player.getY() - from.y) / look.y;
            aim = from.add(look.scale(t));
        }

        double maxDistance = hitBlock ? from.distanceToSqr(block.getLocation()) : from.distanceToSqr(to);
        AABB area = player.getBoundingBox().inflate(24);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, from, to, area,
                e -> !e.isSpectator() && e.isPickable() && !IsoCutaway.isSliced(e.blockPosition()),
                maxDistance);
        if (entity != null) aim = entity.getEntity().getBoundingBox().getCenter();

        HitResult result = BlockHitResult.miss(aim, Direction.UP, BlockPos.containing(aim));
        mc.crosshairPickEntity = null;
        inReach = false;

        if (QuickAccess.hovered() < 0) {
            if (entity != null) {
                Entity target = entity.getEntity();
                if (player.canInteractWithEntity(target.getBoundingBox(), 0)) {
                    result = entity;
                    inReach = true;
                    if (target instanceof LivingEntity || target instanceof ItemFrame) {
                        mc.crosshairPickEntity = target;
                    }
                }
            } else if (hitBlock && player.canInteractWithBlock(block.getBlockPos(), 0)) {
                result = block;
                inReach = true;
            }
            if (mc.screen == null) turnPlayer(mc, player, aim);
        }
        mc.hitResult = result;
    }

    /** Like Minecraft's own block ray, but it ignores blocks hidden by the cutaway. */
    private static BlockHitResult clipVisible(Level level, LocalPlayer player, Vec3 from, Vec3 to) {
        return BlockGetter.<BlockHitResult, CollisionContext>traverseBlocks(from, to, CollisionContext.of(player),
                (context, pos) -> {
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || IsoCutaway.isHidden(pos, state)) return null;
                    return level.clipWithInteractionOverride(from, to, pos, state.getShape(level, pos, context), state);
                },
                context -> BlockHitResult.miss(to, Direction.UP, BlockPos.containing(to)));
    }

    /** Face the cursor, or face the way we are running while sprinting. */
    private static void turnPlayer(Minecraft mc, LocalPlayer player, Vec3 aim) {
        float forward = (player.input.up ? 1 : 0) - (player.input.down ? 1 : 0);
        float left = (player.input.left ? 1 : 0) - (player.input.right ? 1 : 0);
        boolean moving = forward != 0 || left != 0;
        boolean acting = mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || player.isUsingItem();
        boolean sprinting = mc.options.keySprint.isDown() || player.isSprinting();

        float newYaw = player.getYRot();
        float newPitch;
        if (moving && sprinting && !acting) {
            newYaw = walkYaw(player.input) - (float) Math.toDegrees(Math.atan2(left, forward));
            newPitch = 0;
        } else {
            Vec3 d = aim.subtract(player.getEyePosition());
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            if (flat > 0.3) newYaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90F;
            newPitch = (float) -Math.toDegrees(Math.atan2(d.y, flat));
        }
        player.setYRot(player.getYRot() + Mth.wrapDegrees(newYaw - player.getYRot()));
        player.setXRot(Mth.clamp(newPitch, -90F, 90F));
    }
}
