package com.iso.cam;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Runs on the server too (single player has one built in), because it checks how high players step. */
@Mod("isocam")
public class AutoStep {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("isocam", "auto_step");
    /** Normal step height is 0.6, so this makes 1.1: full blocks yes, fences no. */
    private static final AttributeModifier BONUS =
            new AttributeModifier(ID, 0.5, AttributeModifier.Operation.ADD_VALUE);

    public AutoStep(IEventBus modBus) {
        modBus.addListener(AutoStep::register);
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        // optional = you can still join servers that don't have this mod
        event.registrar("1").optional().playToServer(Payload.TYPE, Payload.CODEC, AutoStep::handle);
    }

    private static void handle(Payload payload, IPayloadContext context) {
        AttributeInstance step = context.player().getAttribute(Attributes.STEP_HEIGHT);
        if (step == null) return;
        if (payload.on()) step.addOrUpdateTransientModifier(BONUS);
        else step.removeModifier(ID);
    }

    public record Payload(boolean on) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Payload> TYPE = new CustomPacketPayload.Type<>(ID);
        public static final StreamCodec<ByteBuf, Payload> CODEC =
                StreamCodec.composite(ByteBufCodecs.BOOL, Payload::on, Payload::new);

        @Override
        public CustomPacketPayload.Type<Payload> type() { return TYPE; }
    }
}
