package dev.ringworld.mixin;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTicketStorageAccess;
import net.minecraft.world.level.TicketStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Direct ticket producers can bypass ServerChunkCache. A noncanonical source
 * cannot be reached again by the periodic graph when its ticket is withdrawn. */
@Mixin(TicketStorage.class)
abstract class TicketStorageMixin implements RingTicketStorageAccess {
    @Unique private RingGeometry ringworld$geometry;

    @Override public void ringworld$bindTickets(RingGeometry geometry) {
        ringworld$geometry = geometry;
    }

    @ModifyVariable(method = {
            "addTicket(JLnet/minecraft/server/level/Ticket;)Z",
            "removeTicket(JLnet/minecraft/server/level/Ticket;)Z",
            "getTickets(J)Ljava/util/List;"
    }, at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 3)
    private long ringworld$canonicalTicketKey(long key) {
        return RingTicketStorageAccess.canonical(key, ringworld$geometry);
    }
}
