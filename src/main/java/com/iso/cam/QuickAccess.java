package com.iso.cam;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The row of icons for chests, furnaces, crafting tables etc. within reach. */
public final class QuickAccess {
    public record Station(BlockPos pos, ItemStack icon) {}

    public static final int SLOT = 22;
    public static final int LEFT = 4;
    private static final int MAX_ICONS = 9;

    private static List<Station> stations = List.of();
    private static int timer;

    private QuickAccess() {}

    public static List<Station> stations() { return stations; }

    public static int top() {
        return (Minecraft.getInstance().getWindow().getGuiScaledHeight() - stations.size() * SLOT) / 2;
    }

    /** Which icon the cursor is over, or -1. */
    public static int hovered() {
        double x = IsoCamera.guiCursorX() - LEFT;
        double y = IsoCamera.guiCursorY() - top();
        if (x < 0 || x >= SLOT || y < 0) return -1;
        int index = (int) (y / SLOT);
        return index < stations.size() ? index : -1;
    }

    public static void tick() {
        if (!IsoCamera.isActive()) {
            stations = List.of();
            timer = 0;
            return;
        }
        if (timer-- > 0) return;
        timer = 4;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;
        if (player == null || level == null) return;

        int r = Math.min(8, (int) Math.ceil(player.blockInteractionRange()) + 1);
        BlockPos centre = player.blockPosition();
        List<Station> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-r, -r, -r), centre.offset(r, r, r))) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || !player.canInteractWithBlock(pos, 0)) continue;
            if (!(state.getBlock() instanceof EnderChestBlock) && state.getMenuProvider(level, pos) == null) continue;
            if (isSecondHalf(state, pos, player)) continue;
            ItemStack icon = new ItemStack(state.getBlock());
            if (!icon.isEmpty()) found.add(new Station(pos.immutable(), icon));
        }
        Vec3 eye = player.getEyePosition();
        found.sort(Comparator.comparingDouble(s -> Vec3.atCenterOf(s.pos()).distanceToSqr(eye)));
        stations = List.copyOf(found.subList(0, Math.min(MAX_ICONS, found.size())));
    }

    /** Show a double chest once, not twice. */
    private static boolean isSecondHalf(BlockState state, BlockPos pos, LocalPlayer player) {
        return state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT
                && player.canInteractWithBlock(pos.relative(ChestBlock.getConnectedDirection(state)), 0);
    }

    public static void open(int index) {
        Minecraft mc = Minecraft.getInstance();
        if (index < 0 || index >= stations.size() || mc.player == null || mc.gameMode == null) return;
        if (mc.player.isSecondaryUseActive()) return; // sneaking would place a block instead
        BlockPos pos = stations.get(index).pos();
        if (!mc.player.canInteractWithBlock(pos, 0)) return;
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
