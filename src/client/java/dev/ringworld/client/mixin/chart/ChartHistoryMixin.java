package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingChartShift;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Entity.class)
abstract class ChartHistoryMixin implements dev.ringworld.client.chart.ChartHistory {
    @Shadow public Optional<BlockPos> mainSupportingBlockPos;

    @Override
    public void ringworld$shiftHistory(RingChartShift s) {
        Entity entity = (Entity) (Object) this;
        var support = mainSupportingBlockPos;
        var box = entity.getBoundingBox();
        entity.setPosRaw(entity.getX() + s.dx(), entity.getY(), entity.getZ() + s.dz());
        entity.setBoundingBox(box.move(s.dx(), 0, s.dz()));
        entity.xo += s.dx();
        entity.zo += s.dz();
        entity.xOld += s.dx();
        entity.zOld += s.dz();
        mainSupportingBlockPos = support.map(pos -> pos.offset(s.dx(), 0, s.dz()));
        // The visible pose and the base for the next relative packet can have different owners.
        var ring = ClientRingState.terrainGeometry();
        s.shiftPacketBase(entity.getPositionCodec(),
                pos -> ring != null && ExternalChunkSpace.owns(entity.level(), ring, pos));
        if (entity instanceof Player player) {
            player.xCloakO += s.dx();
            player.zCloakO += s.dz();
            player.xCloak += s.dx();
            player.zCloak += s.dz();
        }
        if (entity instanceof dev.ringworld.client.chart.LastSent local) local.ringworld$lastSent(s);
        ChartParticipant.shift(entity, s);
    }
}
