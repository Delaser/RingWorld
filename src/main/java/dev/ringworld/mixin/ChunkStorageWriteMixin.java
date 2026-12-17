package dev.ringworld.mixin;

import dev.ringworld.server.RingChunkWriteAccess;
import dev.ringworld.server.RingChunkWriteTracker;
import java.util.concurrent.CompletableFuture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** On 1.20.1 the storage write discards its worker future after submission. */
@Mixin(ChunkStorage.class)
abstract class ChunkStorageWriteMixin {
    // This call is exclusively on the older-version branch. Keep the explicit
    // vanilla shouldSave hint on the upgraded in-memory tag for the reader.
    @ModifyArg(method = "upgradeChunkTag", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtUtils;addCurrentDataVersion(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;"), index = 0)
    private CompoundTag ringworld$preserveUpgrade(CompoundTag tag) {
        if ((Object) this instanceof RingChunkWriteAccess access && access.ringworld$chunkWrites() != null)
            tag.putBoolean("shouldSave", true);
        return tag;
    }

    @Redirect(method = "write", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/storage/IOWorker;store(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Void> ringworld$observeCompletion(IOWorker worker, ChunkPos pos, CompoundTag data) {
        RingChunkWriteTracker tracker = (Object) this instanceof RingChunkWriteAccess access
                ? access.ringworld$chunkWrites() : null;
        return tracker == null ? worker.store(pos, data) : tracker.track(() -> worker.store(pos, data));
    }
}
