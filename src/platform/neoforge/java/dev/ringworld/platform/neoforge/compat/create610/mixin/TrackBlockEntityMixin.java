package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610BezierCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610ClientLevelIdentity;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackBlockEntityAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackBlockEntityRegistry;
import dev.ringworld.server.RingBlockEntityLoadContext;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingGeometry;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Atomic canonical/server and transient presentation/client curve ownership. */
@Mixin(value = TrackBlockEntity.class, remap = false)
public abstract class TrackBlockEntityMixin implements RingCreate610TrackBlockEntityAccess {
    @Shadow Map<BlockPos, BezierConnection> connections;

    @Unique private CompoundTag ringworld$canonicalClientSource;
    @Unique private CompoundTag ringworld$pendingSource;
    @Unique private HolderLookup.Provider ringworld$pendingRegistries;
    @Unique private boolean ringworld$pendingClientPacket;
    @Unique private boolean ringworld$forcePending;

    @Invoker("read")
    protected abstract void ringworld$invokeRead(
            CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket);

    @WrapMethod(method = "read(Lnet/minecraft/nbt/CompoundTag;"
            + "Lnet/minecraft/core/HolderLookup$Provider;Z)V",
            require = 1, expect = 1, allow = 1)
    private void ringworld$readTrackConnections(
            CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket,
            Operation<Void> original) {
        BlockEntity owner = (BlockEntity) (Object) this;
        CompoundTag source = tag.copy();
        ringworld$validateNonConnectionFields(source);
        RingGeometry geometry = ringworld$forcePending
                ? null : ringworld$geometryForRead(owner, clientPacket);
        CompoundTag prepared;
        if (geometry == null) {
            prepared = source.copy();
            prepared.put("Connections", new ListTag());
            ringworld$pendingSource = source;
            ringworld$pendingRegistries = registries;
            ringworld$pendingClientPacket = clientPacket;
        } else {
            prepared = ringworld$normalizedTag(source, owner.getBlockPos(), geometry, clientPacket);
            ringworld$pendingSource = null;
            ringworld$pendingRegistries = null;
        }

        Map<BlockPos, BezierConnection> previous = connections;
        connections = new LinkedHashMap<>();
        try {
            original.call(prepared, registries, clientPacket);
        } catch (RuntimeException | Error failure) {
            connections = previous;
            throw failure;
        }

        if (clientPacket) {
            ringworld$canonicalClientSource = source;
            RingCreate610TrackBlockEntityRegistry.register(this);
        }
    }

    @WrapMethod(method = "addConnection(Lcom/simibubi/create/content/trains/track/"
            + "BezierConnection;)V", require = 1, expect = 1, allow = 1)
    private void ringworld$addCanonicalConnection(
            BezierConnection connection, Operation<Void> original) {
        BlockEntity owner = (BlockEntity) (Object) this;
        RingGeometry geometry = ringworld$geometryForAttachedOwner(owner);
        if (geometry == null) {
            original.call(connection);
            return;
        }
        Map<BlockPos, BezierConnection> normalized = owner.getLevel().isClientSide()
                ? RingCreate610BezierCoordinates.normalizeClientConnections(
                        owner.getBlockPos(), java.util.List.of(connection), geometry)
                : RingCreate610BezierCoordinates.normalizeServerConnections(
                        owner.getBlockPos(), java.util.List.of(connection), geometry);
        original.call(normalized.values().iterator().next());
    }

    @WrapMethod(method = "writeTurns(Lnet/minecraft/nbt/CompoundTag;Z)V",
            require = 1, expect = 1, allow = 1)
    private void ringworld$writeCanonicalConnections(
            CompoundTag tag, boolean restored, Operation<Void> original) {
        BlockEntity owner = (BlockEntity) (Object) this;
        RingGeometry geometry = ringworld$geometryForAttachedOwner(owner);
        if (geometry == null) {
            if (owner.getLevel() instanceof ServerLevel)
                throw new IllegalStateException("Create track BE write has no RingWorld geometry");
            original.call(tag, restored);
            return;
        }
        if (!owner.getLevel().isClientSide()) {
            connections = RingCreate610BezierCoordinates.normalizeServerConnections(
                    owner.getBlockPos(), connections.values(), geometry);
            original.call(tag, restored);
            return;
        }
        Map<BlockPos, BezierConnection> presentation = connections;
        connections = RingCreate610BezierCoordinates.normalizeCanonicalConnections(
                owner.getBlockPos(), presentation.values(), geometry);
        try {
            original.call(tag, restored);
        } finally {
            connections = presentation;
        }
    }

    @Inject(method = "initialize()V", at = @At("HEAD"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$finishServerReadBeforeInitialize(CallbackInfo ci) {
        ringworld$finishPendingIfPossible();
    }

    @Inject(method = "lazyTick()V", at = @At("HEAD"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$finishDeferredReadBeforeLazyTick(CallbackInfo ci) {
        ringworld$finishPendingIfPossible();
    }

    @Inject(method = {"invalidate()V", "remove()V"}, at = @At("RETURN"),
            require = 3, expect = 3, allow = 3)
    private void ringworld$discardConnectionLifecycle(CallbackInfo ci) {
        ringworld$discardTrackConnectionState();
    }

    @Override
    public void ringworld$reconcileTrackConnections(RingGeometry geometry) {
        BlockEntity owner = (BlockEntity) (Object) this;
        Level level = owner.getLevel();
        if (owner.isRemoved() || level == null || !level.isClientSide()
                || !RingNether.periodic(level.dimension())
                || !RingCreate610ClientLevelIdentity.owns(level)) {
            ringworld$discardTrackConnectionState();
            return;
        }
        if (ringworld$pendingSource != null) ringworld$finishPendingIfPossible();
    }

    @Override
    public void ringworld$quarantineTrackConnections() {
        if (ringworld$canonicalClientSource == null) return;
        CompoundTag source = ringworld$canonicalClientSource.copy();
        HolderLookup.Provider registries = ringworld$pendingRegistries;
        BlockEntity owner = (BlockEntity) (Object) this;
        if (registries == null && owner.getLevel() != null)
            registries = owner.getLevel().registryAccess();
        if (registries == null) {
            connections = new LinkedHashMap<>();
            ringworld$pendingSource = source;
            ringworld$pendingClientPacket = true;
            return;
        }
        ringworld$forcePending = true;
        try {
            ringworld$invokeRead(source, registries, true);
        } finally {
            ringworld$forcePending = false;
        }
    }

    @Override
    public void ringworld$discardTrackConnectionState() {
        ringworld$canonicalClientSource = null;
        ringworld$pendingSource = null;
        ringworld$pendingRegistries = null;
        RingCreate610TrackBlockEntityRegistry.unregister(this);
    }

    @Override
    public java.util.Set<BlockPos> ringworld$connectionKeys() {
        return java.util.Set.copyOf(connections.keySet());
    }

    @Unique
    private void ringworld$finishPendingIfPossible() {
        if (ringworld$pendingSource == null || ringworld$pendingRegistries == null) return;
        BlockEntity owner = (BlockEntity) (Object) this;
        RingGeometry geometry = ringworld$geometryForRead(owner, ringworld$pendingClientPacket);
        if (geometry == null) return;
        CompoundTag source = ringworld$pendingSource;
        HolderLookup.Provider registries = ringworld$pendingRegistries;
        boolean clientPacket = ringworld$pendingClientPacket;
        ringworld$invokeRead(source, registries, clientPacket);
    }

    @Unique
    private static RingGeometry ringworld$geometryForRead(
            BlockEntity owner, boolean clientPacket) {
        if (!clientPacket) {
            RingGeometry loading = RingBlockEntityLoadContext.activeGeometryOrNull();
            if (loading != null) return loading;
            Level level = owner.getLevel();
            return level instanceof ServerLevel serverLevel
                    && RingNether.periodic(level.dimension())
                    ? RingWorldServer.geometryFor(serverLevel.getServer().overworld()) : null;
        }
        Level level = owner.getLevel();
        if (level == null || !level.isClientSide() || !RingNether.periodic(level.dimension())
                || !RingCreate610ClientLevelIdentity.owns(level)) return null;
        return ClientRingState.terrainGeometry();
    }

    @Unique
    private static RingGeometry ringworld$geometryForAttachedOwner(BlockEntity owner) {
        Level level = owner.getLevel();
        if (level == null || !RingNether.periodic(level.dimension())) return null;
        if (level instanceof ServerLevel serverLevel)
            return RingWorldServer.geometryFor(serverLevel.getServer().overworld());
        if (!level.isClientSide() || !RingCreate610ClientLevelIdentity.owns(level)) return null;
        return ClientRingState.terrainGeometry();
    }

    @Unique
    private static CompoundTag ringworld$normalizedTag(
            CompoundTag source, BlockPos owner, RingGeometry geometry, boolean clientPacket) {
        ListTag encodedConnections = source.getList("Connections", Tag.TAG_COMPOUND);
        java.util.ArrayList<BezierConnection> parsed =
                new java.util.ArrayList<>(encodedConnections.size());
        for (Tag encoded : encodedConnections)
            parsed.add(new BezierConnection((CompoundTag) encoded, owner));
        Map<BlockPos, BezierConnection> normalized = clientPacket
                ? RingCreate610BezierCoordinates.normalizeClientConnections(owner, parsed, geometry)
                : RingCreate610BezierCoordinates.normalizeServerConnections(owner, parsed, geometry);
        CompoundTag prepared = source.copy();
        ListTag replacement = new ListTag();
        for (BezierConnection connection : normalized.values())
            replacement.add(connection.write(owner));
        prepared.put("Connections", replacement);
        return prepared;
    }

    @Unique
    private static void ringworld$validateNonConnectionFields(CompoundTag source) {
        if (!source.contains("Connections", Tag.TAG_LIST)
                || (!source.getList("Connections", Tag.TAG_COMPOUND).isEmpty()
                        && source.getList("Connections", Tag.TAG_COMPOUND).getElementType()
                                != Tag.TAG_COMPOUND))
            throw new IllegalStateException("Create track BE Connections must be a compound list");
        if (source.contains("BoundLocation")
                && (!source.contains("BoundLocation", Tag.TAG_COMPOUND)
                        || !source.contains("BoundDimension", Tag.TAG_STRING)
                        || ResourceLocation.tryParse(source.getString("BoundDimension")) == null))
            throw new IllegalStateException("Create track BE BoundLocation is malformed");
    }
}
