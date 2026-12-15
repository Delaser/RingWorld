package dev.ringworld.mixin.c2me;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.ringworld.server.C2meRingPeriod;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem", remap = false)
abstract class ChunkSystemMixin implements C2meRingPeriod {
    @Shadow @Final private ChunkMap tacs;

    @Unique private C2meRingPeriod ringworld$lockManager;

    @WrapWithCondition(method = "<init>", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lcom/ishland/c2me/rewrites/chunksystem/common/TheChunkSystem;schedulingManager:Lcom/ishland/c2me/base/common/scheduler/SchedulingManager;"))
    private boolean ringworld$rememberLockManager(@Coerce Object owner, @Coerce Object manager) {
        ringworld$lockManager = (C2meRingPeriod)manager;
        return true;
    }

    // Vanilla publishes ticket levels on the owning server thread, before creating holders.
    @Inject(method = "vanillaIf$setLevel", at = @At("HEAD"))
    private void ringworld$bindWorld(long pos, int level, CallbackInfoReturnable<?> ci) {
        if (ringworld$chart() != null) return;
        var world = ((ChunkMapLevelAccessor)tacs).ringworld$level();
        if (!RingWorldServer.periodic(world)) return;
        var chart = new C2meRingPeriod.Chart(RingWorldServer.geometryFor(world), new java.lang.ref.WeakReference<>(world));
        ringworld$lockManager.ringworld$setChart(chart);
        ringworld$setChart(chart);
    }

    @Inject(method = {"onItemConstruct", "onItemCreation"}, at = @At("HEAD"))
    private void ringworld$bindHolder(@Coerce Object holder, CallbackInfo ci) {
        ((C2meRingPeriod)holder).ringworld$setChart(ringworld$chart());
    }
}
