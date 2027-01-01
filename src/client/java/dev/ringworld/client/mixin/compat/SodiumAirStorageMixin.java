package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumAirGraph;
import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.storage.QueuedSectionStorage", remap = false)
abstract class SodiumAirStorageMixin implements SodiumAirGraph.Storage {
    @Shadow @Final private Long2ReferenceMap<Object> sections;
    @Shadow @Final private Long2ReferenceMap<Object> queuedPuts;
    @Shadow @Final private LongSet queuedRemovals;
    @Shadow private boolean isQueueing;

    @Override public Long2ReferenceMap<Object> ringworld$idleTable() {
        return SodiumAirGraph.available(isQueueing, !queuedPuts.isEmpty(), !queuedRemovals.isEmpty())
                ? sections : null;
    }
}
