package dev.ringworld.platform.neoforge.compat.create610.mixin;

import dev.ringworld.server.RingNether;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackMaterial;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackEdgeAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610BezierCoordinates;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackGraphAccess;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackIntersections;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRuntime;
import dev.ringworld.world.RingTrackCompatibilityFields;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TrackEdge.class, remap = false)
public abstract class TrackEdgeMixin implements RingCreate610TrackEdgeAccess {
    @Shadow BezierConnection turn;
    @Unique private final Object ringworld$trackGenerationToken = new Object();
    @Unique private RingTrackCompatibilitySchema ringworld$trackSchema;
    @Unique private int ringworld$xWinding;
    @Unique private boolean ringworld$trackReady;
    @Unique private boolean ringworld$periodicOverworld;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$initializeConstructedEdge(
            TrackNode node1, TrackNode node2, BezierConnection turn, TrackMaterial material,
            CallbackInfo ci) {
        RingCreate610TrackRuntime.initializeConstructedEdge((TrackEdge) (Object) this);
    }

    @Override
    public Object ringworld$trackGenerationToken() {
        return ringworld$trackGenerationToken;
    }

    @Override
    public RingTrackCompatibilitySchema ringworld$trackSchemaOrNull() {
        return ringworld$trackSchema;
    }

    @Override
    public int ringworld$xWindingLaps() {
        if (ringworld$trackSchema == null)
            throw new IllegalStateException("Create directed edge has no RingWorld schema");
        return ringworld$xWinding;
    }

    @Override
    public boolean ringworld$trackReady() {
        return ringworld$trackSchema != null && ringworld$trackReady;
    }

    @Override
    public void ringworld$initializeTrackEdge(
            RingTrackCompatibilitySchema schema, int winding, boolean ready) {
        TrackEdge edge = (TrackEdge) (Object) this;
        if (winding == Integer.MIN_VALUE)
            throw new IllegalStateException("Create directed-edge winding cannot be reversed exactly");
        if (ringworld$trackSchema != null) {
            ringworld$trackSchema.requireCompatible(schema);
            if (ringworld$xWinding != winding)
                throw new IllegalStateException("Create directed-edge winding changed for one identity");
            ringworld$trackReady = ready;
            return;
        }
        RingCreate610TrackRuntime.requireCanonical(edge.node1.getLocation(), schema);
        RingCreate610TrackRuntime.requireCanonical(edge.node2.getLocation(), schema);
        boolean periodic = edge.node1.getLocation().dimension == edge.node2.getLocation().dimension
                && RingNether.periodic(edge.node1.getLocation().dimension);
        if (!periodic && winding != 0)
            throw new IllegalStateException("non-Overworld Create edge has nonzero RingWorld winding");
        ringworld$trackSchema = schema;
        ringworld$xWinding = winding;
        ringworld$periodicOverworld = periodic;
        if (periodic && turn != null) {
            turn = RingCreate610BezierCoordinates.normalizeDirected(
                    turn, edge.node1, edge.node2, schema, winding);
        }
        ringworld$trackReady = ready;
    }

    @Override
    public void ringworld$reconcileTrackReady(RingTrackCompatibilitySchema schema) {
        if (ringworld$trackSchema == null)
            throw new IllegalStateException("Create directed edge is missing RingWorld schema");
        ringworld$trackSchema.requireCompatible(schema);
        ringworld$trackReady = true;
    }

    @Override
    public void ringworld$markTrackPending() {
        ringworld$trackReady = false;
    }

    @Inject(method = "getLength()D", at = @At("HEAD"), cancellable = true,
            require = 1, expect = 1, allow = 1)
    private void ringworld$periodicLength(CallbackInfoReturnable<Double> cir) {
        if (!ringworld$periodicOverworld) return;
        ringworld$requireReady();
        TrackEdge edge = (TrackEdge) (Object) this;
        if (turn != null) return;
        Vec3 start = edge.node1.getLocation().getLocation();
        Vec3 end = RingCreate610TrackRuntime.periodicEnd(
                edge, ringworld$trackSchema, ringworld$xWinding);
        cir.setReturnValue(start.distanceTo(end));
    }

    @Inject(method = "getPosition(Lcom/simibubi/create/content/trains/graph/TrackGraph;D)"
                    + "Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), cancellable = true, require = 1, expect = 1, allow = 1)
    private void ringworld$periodicPosition(
            TrackGraph graph, double t, CallbackInfoReturnable<Vec3> cir) {
        if (!ringworld$periodicOverworld) return;
        ringworld$requireReady();
        TrackEdge edge = (TrackEdge) (Object) this;
        if (turn != null) return;
        Vec3 start = edge.node1.getLocation().getLocation();
        Vec3 end = RingCreate610TrackRuntime.periodicEnd(
                edge, ringworld$trackSchema, ringworld$xWinding);
        cir.setReturnValue(new Vec3(
                start.x + (end.x - start.x) * t,
                start.y + (end.y - start.y) * t,
                start.z + (end.z - start.z) * t));
    }

    @Inject(method = "write(Lcom/simibubi/create/content/trains/graph/DimensionPalette;)"
                    + "Lnet/minecraft/nbt/CompoundTag;",
            at = @At("RETURN"), require = 1, expect = 1, allow = 1)
    private void ringworld$writeWinding(
            DimensionPalette dimensions, CallbackInfoReturnable<CompoundTag> cir) {
        if (ringworld$trackSchema == null)
            throw new IllegalStateException("cannot save Create edge without RingWorld schema");
        cir.getReturnValue().putInt(
                RingTrackCompatibilityFields.EDGE_X_WINDING, ringworld$xWinding);
    }

    @WrapMethod(method = "read(Lcom/simibubi/create/content/trains/graph/TrackNode;"
            + "Lcom/simibubi/create/content/trains/graph/TrackNode;Lnet/minecraft/nbt/CompoundTag;"
            + "Lcom/simibubi/create/content/trains/graph/TrackGraph;"
            + "Lcom/simibubi/create/content/trains/graph/DimensionPalette;)"
            + "Lcom/simibubi/create/content/trains/graph/TrackEdge;",
            require = 1, expect = 1, allow = 1)
    private static TrackEdge ringworld$readWinding(
            TrackNode node1, TrackNode node2, CompoundTag tag, TrackGraph graph,
            DimensionPalette dimensions, Operation<TrackEdge> original) {
        RingTrackCompatibilitySchema schema =
                ((RingCreate610TrackGraphAccess) graph).ringworld$trackSchemaOrNull();
        if (schema == null) return original.call(node1, node2, tag, graph, dimensions);
        if (!tag.contains(RingTrackCompatibilityFields.EDGE_X_WINDING, Tag.TAG_INT))
            throw new IllegalStateException("exact RingWorld/Create graph edge is missing winding");
        int winding = tag.getInt(RingTrackCompatibilityFields.EDGE_X_WINDING);
        boolean ready = ((RingCreate610TrackGraphAccess) graph).ringworld$trackReady();
        return RingCreate610TrackRuntime.withReadEdgeConstruction(
                node1, node2, schema, winding, ready,
                () -> original.call(node1, node2, tag, graph, dimensions));
    }

    @Inject(method = "getNormal(Lcom/simibubi/create/content/trains/graph/TrackGraph;D)"
                    + "Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), require = 1, expect = 1, allow = 1)
    private void ringworld$requireReadyNormal(
            TrackGraph graph, double t, CallbackInfoReturnable<Vec3> cir) {
        if (ringworld$periodicOverworld) ringworld$requireReady();
    }

    @ModifyExpressionValue(method = "getIntersection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;", ordinal = 0),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$intersectionFirstStart(
            Vec3 original, TrackNode node1, TrackNode node2, TrackEdge other,
            TrackNode other1, TrackNode other2) {
        return !ringworld$periodicOverworld ? original
                : RingCreate610TrackIntersections.firstStart(
                        (TrackEdge) (Object) this, node1);
    }

    @ModifyExpressionValue(method = "getIntersection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;", ordinal = 1),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$intersectionFirstEnd(
            Vec3 original, TrackNode node1, TrackNode node2, TrackEdge other,
            TrackNode other1, TrackNode other2) {
        return !ringworld$periodicOverworld ? original
                : RingCreate610TrackIntersections.firstEnd(
                        (TrackEdge) (Object) this, node2);
    }

    @ModifyExpressionValue(method = "getIntersection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;", ordinal = 2),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$intersectionOtherStart(
            Vec3 original, TrackNode node1, TrackNode node2, TrackEdge other,
            TrackNode other1, TrackNode other2) {
        return !ringworld$periodicOverworld ? original
                : RingCreate610TrackIntersections.otherStart(
                        (TrackEdge) (Object) this, node1, node2, other, other1, other2);
    }

    @ModifyExpressionValue(method = "getIntersection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/"
                    + "TrackNodeLocation;getLocation()Lnet/minecraft/world/phys/Vec3;", ordinal = 3),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$intersectionOtherEnd(
            Vec3 original, TrackNode node1, TrackNode node2, TrackEdge other,
            TrackNode other1, TrackNode other2) {
        return !ringworld$periodicOverworld ? original
                : RingCreate610TrackIntersections.otherEnd(
                        (TrackEdge) (Object) this, node1, node2, other, other1, other2);
    }

    @ModifyExpressionValue(method = "getIntersection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/track/"
                    + "BezierConnection;getBounds()Lnet/minecraft/world/phys/AABB;", ordinal = 1),
            require = 1, expect = 1, allow = 1)
    private AABB ringworld$intersectionOtherBounds(
            AABB original, TrackNode node1, TrackNode node2, TrackEdge other,
            TrackNode other1, TrackNode other2) {
        return !ringworld$periodicOverworld ? original
                : RingCreate610TrackIntersections.shiftOtherBounds(
                        original, (TrackEdge) (Object) this, node1, node2,
                        other, other1, other2);
    }

    @ModifyExpressionValue(method = "getIntersection(Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;"
                    + "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/trains/graph/TrackEdge;"
                    + "getPosition(Lcom/simibubi/create/content/trains/graph/TrackGraph;D)"
                    + "Lnet/minecraft/world/phys/Vec3;", ordinal = 2),
            require = 1, expect = 1, allow = 1)
    private Vec3 ringworld$intersectionOtherSample(
            Vec3 original, TrackNode node1, TrackNode node2, TrackEdge other,
            TrackNode other1, TrackNode other2) {
        return !ringworld$periodicOverworld ? original
                : RingCreate610TrackIntersections.shiftOtherSample(
                        original, (TrackEdge) (Object) this, node1, node2,
                        other, other1, other2);
    }

    @Unique
    private void ringworld$requireReady() {
        if (!ringworld$trackReady)
            throw new IllegalStateException(
                    "RingWorld/Create track edge is pending client geometry reconciliation");
    }
}
