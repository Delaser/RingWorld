package dev.ringworld.mixin.rail;

import dev.ringworld.world.RingTrackSpace;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Canonicalize a newly discovered key before insertion, never mutate an indexed key. */
@Pseudo
@Mixin(targets = {
        "com.zurrtum.create.content.trains.graph.TrackNodeLocation",
        "com.simibubi.create.content.trains.graph.TrackNodeLocation"
}, remap = false)
abstract class RailNodeMixin extends Vec3i implements RingTrackSpace.Node {
    private RailNodeMixin() { super(0, 0, 0); }
    @Shadow public ResourceKey<Level> dimension;

    @Override public ResourceKey<Level> ringworld$dimension() { return dimension; }

    @Inject(method = {
            "in(Lnet/minecraft/resources/ResourceKey;)Lcom/zurrtum/create/content/trains/graph/TrackNodeLocation;",
            "in(Lnet/minecraft/resources/ResourceKey;)Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;"
    }, at = @At("HEAD"), require = 0)
    private void ringworld$beforeDimension(ResourceKey<Level> key, CallbackInfoReturnable<?> cir) {
        if (dimension != null) return;
        var ring = RingTrackSpace.geometry(key);
        if (ring == null) return;
        setX(RingTrackSpace.canonicalHalf(getX(), ring.circumferenceBlocks()));
        if (ring.toroidal()) setZ(RingTrackSpace.canonicalHalf(getZ(), ring.widthBlocks()));
    }
}
