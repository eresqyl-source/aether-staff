package dev.aetherstaff.network;

import dev.aetherstaff.AetherstaffMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Sent to every player close enough to see the blast. Carries the tier, the impact position
 * and how many ticks the cutscene should last. The client does all the drawing.
 */
public record CutsceneS2CPayload(int tier, BlockPos pos, int durationTicks) implements CustomPayload {

    public static final CustomPayload.Id<CutsceneS2CPayload> ID =
            new CustomPayload.Id<>(Identifier.of(AetherstaffMod.MOD_ID, "cutscene"));

    public static final PacketCodec<RegistryByteBuf, CutsceneS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeVarInt(payload.tier());
                buf.writeBlockPos(payload.pos());
                buf.writeVarInt(payload.durationTicks());
            },
            buf -> new CutsceneS2CPayload(buf.readVarInt(), buf.readBlockPos(), buf.readVarInt()));

    @Override
    public CustomPayload.Id<? extends CustomPayload> getId() {
        return ID;
    }
}
