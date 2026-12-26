package com.iso.cam;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@Mod(value = IsoCamMod.MOD_ID, dist = Dist.CLIENT)
public class IsoCamMod {
    public static final String MOD_ID = "isocam";

    private static final KeyMapping TOGGLE = key("toggle", GLFW.GLFW_KEY_F7);
    private static final KeyMapping ROTATE_RIGHT = key("rotate_right", GLFW.GLFW_KEY_R);
    private static final KeyMapping ROTATE_LEFT = key("rotate_left", GLFW.GLFW_KEY_Z);
    private static final KeyMapping SMART_ROTATION = key("smart_rotation", GLFW.GLFW_KEY_N);
    private static final KeyMapping EDGE_GUARD = key("edge_guard", GLFW.GLFW_KEY_J);
    private static final KeyMapping TILT_UP = key("tilt_up", GLFW.GLFW_KEY_UP);
    private static final KeyMapping TILT_DOWN = key("tilt_down", GLFW.GLFW_KEY_DOWN);
    private static final KeyMapping OPEN_NEAREST = key("open_nearest", GLFW.GLFW_KEY_G);
    private static final KeyMapping CUTAWAY = key("cutaway", GLFW.GLFW_KEY_V);
    private static final KeyMapping CUT_UP = key("cut_up", GLFW.GLFW_KEY_PAGE_UP);
    private static final KeyMapping CUT_DOWN = key("cut_down", GLFW.GLFW_KEY_PAGE_DOWN);

    public IsoCamMod(IEventBus modBus) {
        modBus.addListener(IsoCamMod::registerKeys);
        modBus.addListener(IsoCamMod::registerHud);
        NeoForge.EVENT_BUS.addListener(IsoCamMod::onTick);
        NeoForge.EVENT_BUS.addListener(IsoCamMod::onScroll);
        NeoForge.EVENT_BUS.addListener(IsoCamMod::onMove);
        NeoForge.EVENT_BUS.addListener(IsoCamMod::onClick);
        NeoForge.EVENT_BUS.addListener(EdgeGuard::render);
    }

    private static KeyMapping key(String name, int defaultKey) {
        return new KeyMapping("key.isocam." + name, defaultKey, "key.categories.isocam");
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE);
        event.register(ROTATE_RIGHT);
        event.register(ROTATE_LEFT);
        event.register(SMART_ROTATION);
        event.register(EDGE_GUARD);
        event.register(TILT_UP);
        event.register(TILT_DOWN);
        event.register(OPEN_NEAREST);
        event.register(CUTAWAY);
        event.register(CUT_UP);
        event.register(CUT_DOWN);
    }

    private static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(MOD_ID, "hud"),
                (graphics, delta) -> IsoHud.render(graphics));
    }

    private static void onTick(ClientTickEvent.Post event) {
        while (TOGGLE.consumeClick()) IsoCamera.toggle();
        boolean active = IsoCamera.isActive();
        while (ROTATE_RIGHT.consumeClick()) if (active) IsoCamera.rotate(1);
        while (ROTATE_LEFT.consumeClick()) if (active) IsoCamera.rotate(-1);
        while (SMART_ROTATION.consumeClick()) if (active) SmartRotation.toggle();
        while (EDGE_GUARD.consumeClick()) if (active) EdgeGuard.toggle();
        while (TILT_UP.consumeClick()) if (active) IsoCamera.tilt(3);
        while (TILT_DOWN.consumeClick()) if (active) IsoCamera.tilt(-3);
        while (OPEN_NEAREST.consumeClick()) if (active) QuickAccess.open(0);
        while (CUTAWAY.consumeClick()) if (active) IsoCutaway.nextMode();
        while (CUT_UP.consumeClick()) if (active) IsoCutaway.changeSize(1);
        while (CUT_DOWN.consumeClick()) if (active) IsoCutaway.changeSize(-1);

        IsoCamera.tick();
        IsoCutaway.tick();
        QuickAccess.tick();
        EdgeGuard.tick();
        updateAutoStep();
    }

    private static LocalPlayer stepPlayer;
    private static boolean stepSent;

    /** Tells the server when to let us walk straight up blocks. Off while sneaking, so ledges stay safe. */
    private static void updateAutoStep() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != stepPlayer) { // joined a world, respawned or changed dimension
            stepPlayer = player;
            stepSent = false;
        }
        if (player == null) return;
        boolean wanted = IsoCamera.isActive() && !player.input.shiftKeyDown;
        if (wanted != stepSent && player.connection.hasChannel(AutoStep.Payload.TYPE)) {
            PacketDistributor.sendToServer(new AutoStep.Payload(wanted));
            stepSent = wanted;
        }
    }

    /** Alt + scroll zooms. Normal scrolling still changes hotbar slot. */
    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (IsoCamera.isActive() && Screen.hasAltDown()) {
            IsoCamera.zoom(event.getScrollDeltaY());
            event.setCanceled(true);
        }
    }

    /** Makes W walk up the screen, whichever way the player is facing. */
    private static void onMove(MovementInputUpdateEvent event) {
        if (!IsoCamera.isActive()) return;
        var input = event.getInput();
        double turn = Math.toRadians(IsoCamera.walkYaw(input) - event.getEntity().getYRot());
        float cos = (float) Math.cos(turn);
        float sin = (float) Math.sin(turn);
        float left = input.leftImpulse;
        float forward = input.forwardImpulse;
        input.leftImpulse = left * cos - forward * sin;
        input.forwardImpulse = forward * cos + left * sin;
    }

    private static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!IsoCamera.isActive() || mc.player == null) return;

        int icon = QuickAccess.hovered();
        if (icon >= 0) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (!event.isPickBlock()) QuickAccess.open(icon);
        } else if (event.isUseItem()) {
            // Tell the server where we are looking first, so stairs etc. face the right way.
            mc.player.connection.send(new ServerboundMovePlayerPacket.Rot(
                    mc.player.getYRot(), mc.player.getXRot(), mc.player.onGround()));
        }
    }
}
