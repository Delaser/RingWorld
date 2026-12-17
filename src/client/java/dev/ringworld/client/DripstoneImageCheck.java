package dev.ringworld.client;

import dev.ringworld.world.RingGeometry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Portal fixture for the outline, contact shape and model seed on every adjacent chart. */
final class DripstoneImageCheck {
    private DripstoneImageCheck() {}

    static boolean matches(ClientLevel level, RingGeometry ring) {
        BlockPos pos = new BlockPos(16, 69, 36);
        int across = ring.toroidal() ? 1 : 0;
        for (var state : Blocks.POINTED_DRIPSTONE.getStateDefinition().getPossibleStates()) {
            var outline = state.getShape(level, pos).toAabbs();
            var contact = state.getCollisionShape(level, pos).toAabbs();
            for (int x = -1; x <= 1; x++) {
                for (int z = -across; z <= across; z++) {
                    var image = pos.offset(x * ring.circumferenceBlocks(), 0, z * ring.widthBlocks());
                    if (!ClientRingState.dripstoneOffsetPosition(state, image).equals(pos)
                            || !state.getShape(level, image).toAabbs().equals(outline)
                            || !state.getCollisionShape(level, image).toAabbs().equals(contact)) return false;
                }
            }
        }
        return true;
    }
}
