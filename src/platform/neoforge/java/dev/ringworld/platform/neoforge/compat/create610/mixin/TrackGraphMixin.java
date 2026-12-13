package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.track.BezierConnection;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackEdgeAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(value = TrackGraph.class, remap = false)
public abstract class TrackGraphMixin implements RingCreate610TrackGraphAccess {
    @Shadow int netId;
    @Shadow Map<TrackNodeLocation, TrackNode> nodes;
    @Shadow Map<TrackNode, Map<TrackNode, TrackEdge>> connectionsByNode;

    @Unique private RingTrackCompatibilitySchema ringworld$trackSchema;
    @Unique private boolean ringworld$trackReady;
    @Unique private final Object ringworld$trackGenerationToken = new Object();

    @Inject(method = {"<init>()V", "<init>(Ljava/util/UUID;)V"}, at = @At("RETURN"),
            require = 2, expect = 2, allow = 2)
    private void ringworld$initializeGraph(CallbackInfo ci) {
        var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
        if (context != null) ringworld$initializeTrackSchema(context.schema(), context.ready());
    }

    @Override
    public Object ringworld$trackGenerationToken() {
        return ringworld$trackGenerationToken;
    }

    @Override
    public int ringworld$nativeNetId() {
        return netId;
    }

    @Override
    public RingTrackCompatibilitySchema ringworld$trackSchemaOrNull() {
        return ringworld$trackSchema;
    }

    @Override
    public boolean ringworld$trackReady() {
        return ringworld$trackSchema != null && ringworld$trackReady;
    }

    @Override
    public void ringworld$initializeTrackSchema(
            RingTrackCompatibilitySchema schema, boolean ready) {
        if (ringworld$trackSchema != null) ringworld$trackSchema.requireCompatible(schema);
        else ringworld$trackSchema = schema;
        ringworld$trackReady = false;
        try {
            for (TrackNodeLocation location : nodes.keySet())
                RingCreate610TrackRuntime.requireCanonical(location, schema);
            for (TrackEdge edge : ringworld$uniqueEdges()) {
                RingCreate610TrackEdgeAccess access = (RingCreate610TrackEdgeAccess) edge;
                if (access.ringworld$trackSchemaOrNull() == null) {
                    boolean overworld = edge.node1.getLocation().dimension == edge.node2.getLocation().dimension
                && RingNether.periodic(edge.node1.getLocation().dimension);
                    if (overworld) throw new IllegalStateException(
                            "existing Overworld Create edge lacks directed winding");
                    access.ringworld$initializeTrackEdge(schema, 0, ready);
                } else if (ready) access.ringworld$reconcileTrackReady(schema);
                else access.ringworld$markTrackPending();
            }
            ringworld$trackReady = ready;
        } catch (RuntimeException | Error failure) {
            ringworld$suppressPendingFailure(failure);
            throw failure;
        }
    }

    @Override
    public void ringworld$reconcileTrackReady(RingTrackCompatibilitySchema schema) {
        if (ringworld$trackSchema == null)
            throw new IllegalStateException("Create graph is missing RingWorld schema");
        ringworld$trackSchema.requireCompatible(schema);
        try {
            for (TrackNodeLocation location : nodes.keySet())
                RingCreate610TrackRuntime.requireCanonical(location, schema);
            for (TrackEdge edge : ringworld$uniqueEdges())
                ((RingCreate610TrackEdgeAccess) edge).ringworld$reconcileTrackReady(schema);
            ringworld$trackReady = true;
        } catch (RuntimeException | Error failure) {
            ringworld$suppressPendingFailure(failure);
            throw failure;
        }
    }

    @Override
    public void ringworld$markTrackPending() {
        ringworld$trackReady = false;
        RuntimeException aggregate = null;
        for (TrackEdge edge : ringworld$uniqueEdges()) {
            try {
                ((RingCreate610TrackEdgeAccess) edge).ringworld$markTrackPending();
            } catch (RuntimeException failure) {
                if (aggregate == null) aggregate = failure;
                else aggregate.addSuppressed(failure);
            }
        }
        if (aggregate != null) throw aggregate;
    }

    @WrapMethod(method = "locateNode(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;)"
            + "Lcom/simibubi/create/content/trains/graph/TrackNode;",
            require = 1, expect = 1, allow = 1)
    private TrackNode ringworld$locateCanonical(
            TrackNodeLocation location, Operation<TrackNode> original) {
        return original.call(ringworld$canonical(location));
    }

    @ModifyArgs(method = "createNodeIfAbsent(Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNodeLocation$DiscoveredLocation;)Z",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNode;<init>(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;"
                    + "ILnet/minecraft/world/phys/Vec3;)V"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$canonicalCreatedNode(Args args) {
        args.set(0, ringworld$canonical(args.get(0)));
    }

    @WrapOperation(method = "createNodeIfAbsent(Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNodeLocation$DiscoveredLocation;)Z",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)"
                    + "Ljava/lang/Object;", ordinal = 0),
            require = 1, expect = 1, allow = 1)
    private Object ringworld$lookupCreatedCanonical(
            Map<?, ?> map, Object key, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> original) {
        return original.call(map, key instanceof TrackNodeLocation location
                ? ringworld$canonical(location) : key);
    }

    @ModifyArgs(method = "loadNode(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;"
                    + "ILnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNode;<init>(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;"
                    + "ILnet/minecraft/world/phys/Vec3;)V"),
            require = 1, expect = 1, allow = 1)
    private void ringworld$canonicalLoadedNode(Args args) {
        args.set(0, ringworld$canonical(args.get(0)));
    }

    @Inject(method = "addNode(Lcom/simibubi/create/content/trains/graph/TrackNode;)V",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$validateAddedNode(TrackNode node, CallbackInfo ci) {
        if (ringworld$trackSchema != null)
            RingCreate610TrackRuntime.requireCanonical(node.getLocation(), ringworld$trackSchema);
    }

    @Inject(method = "addNodeIfAbsent(Lcom/simibubi/create/content/trains/graph/TrackNode;)Z",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$validateAddedNodeIfAbsent(
            TrackNode node, CallbackInfoReturnable<Boolean> cir) {
        if (ringworld$trackSchema != null)
            RingCreate610TrackRuntime.requireCanonical(node.getLocation(), ringworld$trackSchema);
    }

    @WrapMethod(method = "removeNode(Lnet/minecraft/world/level/LevelAccessor;"
            + "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;)Z",
            require = 1, expect = 1, allow = 1)
    private boolean ringworld$removeCanonical(
            LevelAccessor level, TrackNodeLocation location, Operation<Boolean> original) {
        if (ringworld$trackSchema == null && level != null) {
            return RingCreate610TrackRuntime.withServerGraphContext(level, () -> {
                ringworld$initializeFromActive();
                return original.call(level, ringworld$canonical(location));
            });
        }
        return original.call(level, ringworld$canonical(location));
    }

    @WrapMethod(method = "connectNodes(Lnet/minecraft/world/level/LevelAccessor;"
            + "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation$DiscoveredLocation;"
            + "Lcom/simibubi/create/content/trains/graph/TrackNodeLocation$DiscoveredLocation;"
            + "Lcom/simibubi/create/content/trains/track/BezierConnection;)V",
            require = 1, expect = 1, allow = 1)
    private void ringworld$connectPeriodic(
            LevelAccessor level, TrackNodeLocation.DiscoveredLocation rawFrom,
            TrackNodeLocation.DiscoveredLocation rawTo, BezierConnection turn,
            Operation<Void> original) {
        RingCreate610TrackRuntime.withServerGraphContext(level, () -> {
            ringworld$initializeFromActive();
            if (ringworld$trackSchema == null) {
                original.call(level, rawFrom, rawTo, turn);
                return;
            }
            TrackNode from = nodes.get(ringworld$canonical(rawFrom));
            TrackNode to = nodes.get(ringworld$canonical(rawTo));
            if (from == null || to == null)
                throw new IllegalStateException("Create edge endpoints are not canonical graph owners");
            RingCreate610TrackRuntime.withConnectedEdgeConstruction(
                    from, to, rawFrom, rawTo, ringworld$trackSchema, ringworld$trackReady,
                    () -> {
                        original.call(level, rawFrom, rawTo, turn);
                        return null;
                    });
        });
    }

    @WrapOperation(method = "connectNodes", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;", ordinal = 0),
            require = 1, expect = 1, allow = 1)
    private Object ringworld$connectLookupFirst(
            Map<?, ?> map, Object key,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> original) {
        return original.call(map, key instanceof TrackNodeLocation location
                ? ringworld$canonical(location) : key);
    }

    @WrapOperation(method = "connectNodes", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;", ordinal = 1),
            require = 1, expect = 1, allow = 1)
    private Object ringworld$connectLookupSecond(
            Map<?, ?> map, Object key,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> original) {
        return original.call(map, key instanceof TrackNodeLocation location
                ? ringworld$canonical(location) : key);
    }

    @Inject(method = "putConnection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;)Z",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$validateConnection(
            TrackNode from, TrackNode to, TrackEdge edge, CallbackInfoReturnable<Boolean> cir) {
        if (ringworld$trackSchema == null) return;
        RingCreate610TrackRuntime.requireCanonical(from.getLocation(), ringworld$trackSchema);
        RingCreate610TrackRuntime.requireCanonical(to.getLocation(), ringworld$trackSchema);
        RingCreate610TrackEdgeAccess access = (RingCreate610TrackEdgeAccess) edge;
        if (access.ringworld$trackSchemaOrNull() == null) {
            boolean overworld = from.getLocation().dimension == to.getLocation().dimension
                && RingNether.periodic(from.getLocation().dimension);
            if (overworld) throw new IllegalStateException(
                    "Create Overworld edge reached graph insertion without directed winding");
            access.ringworld$initializeTrackEdge(ringworld$trackSchema, 0, ringworld$trackReady);
        } else {
            access.ringworld$trackSchemaOrNull().requireCompatible(ringworld$trackSchema);
        }
    }

    @Inject(method = "transferAll(Lcom/simibubi/create/content/trains/graph/TrackGraph;)V",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$validateMerge(TrackGraph target, CallbackInfo ci) {
        ringworld$requireCompatibleGraph(target);
    }

    @Inject(method = "transfer(Lnet/minecraft/world/level/LevelAccessor;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackGraph;)V",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$validateSplit(
            LevelAccessor level, TrackNode node, TrackGraph target, CallbackInfo ci) {
        ringworld$requireCompatibleGraph(target);
    }

    @Unique
    private TrackNodeLocation ringworld$canonical(TrackNodeLocation location) {
        return ringworld$trackSchema == null
                ? location : RingCreate610TrackRuntime.canonicalLocation(location, ringworld$trackSchema);
    }

    @Unique
    private void ringworld$initializeFromActive() {
        var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
        if (context != null) ringworld$initializeTrackSchema(context.schema(), context.ready());
    }

    @Unique
    private void ringworld$requireCompatibleGraph(TrackGraph target) {
        RingCreate610TrackGraphAccess other = (RingCreate610TrackGraphAccess) target;
        if (ringworld$trackSchema == null) ringworld$initializeFromActive();
        if (other.ringworld$trackSchemaOrNull() == null) {
            var context = RingCreate610TrackRuntime.activeGraphContextOrNull();
            if (context != null) other.ringworld$initializeTrackSchema(context.schema(), context.ready());
        }
        if (ringworld$trackSchema == null || other.ringworld$trackSchemaOrNull() == null)
            throw new IllegalStateException("Create graph transfer lacks validated RingWorld owner");
        ringworld$trackSchema.requireCompatible(other.ringworld$trackSchemaOrNull());
    }

    @Unique
    private Set<TrackEdge> ringworld$uniqueEdges() {
        Set<TrackEdge> edges = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Map<TrackNode, TrackEdge> connections : connectionsByNode.values())
            edges.addAll(connections.values());
        return edges;
    }

    @Unique
    private void ringworld$suppressPendingFailure(Throwable primary) {
        try {
            ringworld$markTrackPending();
        } catch (RuntimeException | Error cleanup) {
            primary.addSuppressed(cleanup);
        }
    }
}
