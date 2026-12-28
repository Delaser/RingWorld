package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.ExternalChunkSpace;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingInteractionCoordinates;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundBlockEntityTagQueryPacket;
import net.minecraft.network.protocol.game.ServerboundJigsawGeneratePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCommandBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetJigsawBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetStructureBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Sends canonical ring coordinates while the client keeps logical ones. */
@Mixin(Connection.class)
abstract class ClientConnectionMixin {
    @ModifyVariable(
            method = "send(Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"), argsOnly = true)
    private Packet<?> ringworld$canonicalizeOutboundPosition(Packet<?> packet) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        if (geometry == null) return packet;
        if (packet instanceof ServerboundPlayerActionPacket action) {
            return new ServerboundPlayerActionPacket(action.getAction(), canonical(action.getPos(), geometry),
                    action.getDirection(), action.getSequence());
        }
        if (packet instanceof ServerboundUseItemOnPacket interaction) {
            BlockHitResult hit = interaction.getHitResult();
            // Preserve both the plot block and its fractional face hit in the owner's frame.
            if (external(hit.getBlockPos(), geometry)) return packet;
            Vec3 hitPosition = hit.getLocation();
            RingInteractionCoordinates.CanonicalBlockHit canonical =
                    RingInteractionCoordinates.canonicalizeBlockHit(
                            geometry, hit.getBlockPos().getX(), hitPosition.x);
            BlockHitResult canonicalHit = new BlockHitResult(
                    new Vec3(canonical.hitX(), hitPosition.y, hitPosition.z
                            + (geometry.wrapBlockZ(hit.getBlockPos().getZ()) - hit.getBlockPos().getZ())),
                    hit.getDirection(), new BlockPos(canonical.blockX(),
                            hit.getBlockPos().getY(), geometry.wrapBlockZ(hit.getBlockPos().getZ())),
                    hit.isInside());
            return new ServerboundUseItemOnPacket(interaction.getHand(), canonicalHit, interaction.getSequence());
        }
        if (packet instanceof ServerboundSignUpdatePacket sign) {
            String[] lines = sign.getLines();
            return new ServerboundSignUpdatePacket(canonical(sign.getPos(), geometry), sign.isFrontText(),
                    lines[0], lines[1], lines[2], lines[3]);
        }
        if (packet instanceof ServerboundBlockEntityTagQueryPacket query) {
            return new ServerboundBlockEntityTagQueryPacket(
                    query.getTransactionId(), canonical(query.getPos(), geometry));
        }
        if (packet instanceof ServerboundSetCommandBlockPacket commandBlock) {
            return new ServerboundSetCommandBlockPacket(
                    canonical(commandBlock.getPos(), geometry), commandBlock.getCommand(),
                    commandBlock.getMode(), commandBlock.isTrackOutput(),
                    commandBlock.isConditional(), commandBlock.isAutomatic());
        }
        if (packet instanceof ServerboundSetStructureBlockPacket structureBlock) {
            return new ServerboundSetStructureBlockPacket(
                    canonical(structureBlock.getPos(), geometry), structureBlock.getUpdateType(),
                    structureBlock.getMode(), structureBlock.getName(), structureBlock.getOffset(),
                    structureBlock.getSize(), structureBlock.getMirror(), structureBlock.getRotation(),
                    structureBlock.getData(), structureBlock.isIgnoreEntities(),
                    structureBlock.isShowAir(), structureBlock.isShowBoundingBox(),
                    structureBlock.getIntegrity(), structureBlock.getSeed());
        }
        if (packet instanceof ServerboundSetJigsawBlockPacket jigsawBlock) {
            return new ServerboundSetJigsawBlockPacket(
                    canonical(jigsawBlock.getPos(), geometry), jigsawBlock.getName(),
                    jigsawBlock.getTarget(), jigsawBlock.getPool(), jigsawBlock.getFinalState(),
                    jigsawBlock.getJoint(), jigsawBlock.getSelectionPriority(),
                    jigsawBlock.getPlacementPriority());
        }
        if (packet instanceof ServerboundJigsawGeneratePacket jigsawGenerate) {
            return new ServerboundJigsawGeneratePacket(
                    canonical(jigsawGenerate.getPos(), geometry),
                    jigsawGenerate.levels(), jigsawGenerate.keepJigsaws());
        }
        // 1.21.1 has neither position-bearing pick-block packets nor the
        // later test-block protocol, so there is no coordinate payload to adapt.
        return packet;
    }

    private static boolean external(BlockPos pos, RingGeometry geometry) {
        return ExternalChunkSpace.owns(Minecraft.getInstance().level, geometry, pos);
    }

    private static BlockPos canonical(BlockPos pos, RingGeometry geometry) {
        if (external(pos, geometry)) return pos;
        return dev.ringworld.world.RingBlockCoordinates.canonicalBlockPos(pos, geometry);
    }
}
