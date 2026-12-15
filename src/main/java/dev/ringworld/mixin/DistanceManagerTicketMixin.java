package dev.ringworld.mixin;

import dev.ringworld.world.RingTicketSpace;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TickingTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(DistanceManager.class)
abstract class DistanceManagerTicketMixin implements RingTicketSpace {
    @Unique private ServerLevel ringworld$ticketWorld;
    @Shadow @Final private TickingTracker tickingTicketsTracker;

    @Override
    public void ringworld$bindTicketWorld(ServerLevel world) {
        ringworld$ticketWorld = world;
        ((RingTicketSpace) tickingTicketsTracker).ringworld$bindTicketWorld(world);
    }

    // Keep the original ticket identity and priority. Both edges of the
    // lifecycle must address the same key before any graph work is queued.
    @ModifyVariable(method = {"addTicket(JLnet/minecraft/server/level/Ticket;)V",
            "getTickets(J)Lnet/minecraft/util/SortedArraySet;", "getTicketDebugString(J)Ljava/lang/String;",
            "removeTicket(JLnet/minecraft/server/level/Ticket;)V",
            "inBlockTickingRange(J)Z", "inEntityTickingRange(J)Z"}, at = @At("HEAD"), argsOnly = true)
    private long ringworld$ticketKey(long packed) {
        return RingTicketSpace.canonical(ringworld$ticketWorld, packed);
    }
}
