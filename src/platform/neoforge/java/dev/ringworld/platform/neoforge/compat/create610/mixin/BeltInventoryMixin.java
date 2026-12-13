package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** An autosave can clear the controller chunk's dirty flag while a stack is in transit. */
@Mixin(targets = "com.simibubi.create.content.kinetics.belt.transport.BeltInventory", remap = false)
abstract class BeltInventoryMixin {
    @Shadow(remap = false) @Final private BeltBlockEntity belt;

    @WrapOperation(method = "tick()V", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lcom/simibubi/create/content/kinetics/belt/transport/TransportedItemStack;beltPosition:F"),
            require = 1, allow = 1)
    private void ringworld$saveCrossing(TransportedItemStack item, float position, Operation<Void> write) {
        float previous = item.beltPosition;
        write.call(item, position);
        if ((int) previous == (int) position || previous < 0 || position < 0) return;
        BlockEntity owner = (BlockEntity) (Object) belt;
        if (!(owner.getLevel() instanceof ServerLevel level) || !RingNether.periodic(level.dimension())) return;
        var state = owner.getBlockState();
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return;
        int direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getStepX();
        if (direction == 0) return;
        int x = owner.getBlockPos().getX();
        int length = RingWorldServer.geometryFor(level).circumferenceBlocks();
        int boundary = direction > 0 ? length - x : x + 1;
        if ((previous < boundary) == (position < boundary)) return;

        // Only the owning chunk persists the inventory. No client sync, comparator
        // updates, extra tickets or per-tick dirtiness are necessary for the crossing.
        var chunk = level.getChunkSource().getChunkNow(x >> 4, owner.getBlockPos().getZ() >> 4);
        if (chunk != null) chunk.setUnsaved(true);
    }
}
