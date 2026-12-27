package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(VecDeltaCodec.class)
abstract class ChartPacketMixin implements ChartParticipant {
    @Shadow private Vec3 base;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        // A rider can be rendered in ordinary terrain while the network
        // still encodes its relative updates against a private plot.
        var ring = ClientRingState.terrainGeometry();
        boolean owned = ring != null && ExternalChunkSpace.ownsPosition(
                Minecraft.getInstance().level, ring, base.x, base.z);
        base = s.packetBase(base, owned);
    }
}
