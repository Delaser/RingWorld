package dev.ringworld.world;

public interface RingTickSchedulerAccess {
    void ringworld$setGeometry(RingGeometry geometry);

    default void ringworld$setLevel(net.minecraft.world.level.Level level, RingGeometry geometry) {
        ringworld$setGeometry(geometry);
    }
}
