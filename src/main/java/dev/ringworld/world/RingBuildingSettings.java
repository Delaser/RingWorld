package dev.ringworld.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.stream.Stream;
import dev.ringworld.RingWorldMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Mutable player-placement policy, saved independently of immutable terrain identity. */
public final class RingBuildingSettings extends SavedData {
    private static final String STORAGE_KEY = RingWorldMod.MOD_ID + "/building_settings";
    private static final String OUTSIDE_BUILDING = "outsideBuilding";
    // DFU 6 optionalFieldOf also defaults malformed values. Only absence enables the default.
    private static final Codec<RingBuildingSettings> CODEC = new MapCodec<Boolean>() {
        @Override public <T> DataResult<Boolean> decode(DynamicOps<T> ops, MapLike<T> values) {
            T value = values.get(OUTSIDE_BUILDING);
            return value == null ? DataResult.success(true) : Codec.BOOL.parse(ops, value);
        }

        @Override public <T> RecordBuilder<T> encode(Boolean enabled, DynamicOps<T> ops, RecordBuilder<T> out) {
            return enabled ? out : out.add(OUTSIDE_BUILDING, ops.createBoolean(false));
        }

        @Override public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.of(ops.createString(OUTSIDE_BUILDING));
        }
    }.codec().xmap(RingBuildingSettings::new, RingBuildingSettings::outsideBuilding);
    private boolean outsideBuilding;

    public RingBuildingSettings(boolean enabled) { outsideBuilding = enabled; }
    public boolean outsideBuilding() { return outsideBuilding; }

    public void setOutsideBuilding(boolean enabled) {
        if (outsideBuilding != enabled) { outsideBuilding = enabled; setDirty(); }
    }

    private static RingBuildingSettings load(CompoundTag tag) {
        return CODEC.parse(NbtOps.INSTANCE, tag).result().orElseThrow(
                () -> new IllegalStateException("Could not decode RingWorld building settings"));
    }

    @Override public CompoundTag save(CompoundTag tag) {
        return CODEC.encodeStart(NbtOps.INSTANCE, this).result()
                .filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast).orElseThrow(
                        () -> new IllegalStateException("Could not encode RingWorld building settings"));
    }

    public static RingBuildingSettings get(ServerLevel world) {
        var storage = world.getDataStorage();
        RingBuildingSettings saved = RingSavedDataGuard.get(world, RingBuildingSettings::load, STORAGE_KEY);
        if (saved != null) return saved;
        RingBuildingSettings created = new RingBuildingSettings(true);
        created.setDirty();
        storage.set(STORAGE_KEY, created);
        return created;
    }

    static Codec<RingBuildingSettings> codecForTests() { return CODEC; }

    /** Applies to players; automation and already placed blocks retain vanilla behavior. */
    public static boolean allows(boolean enabled, RingGeometry geometry, int z) {
        return enabled || z >= geometry.minWidthZ() && z <= geometry.maxWidthZ();
    }
}
