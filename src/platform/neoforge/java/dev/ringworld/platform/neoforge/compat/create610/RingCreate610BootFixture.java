package dev.ringworld.platform.neoforge.compat.create610;

import com.simibubi.create.content.trains.entity.Navigation;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.track.CurvedTrackSelectionPacket;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import dev.ringworld.RingWorldMod;
import dev.ringworld.platform.neoforge.compat.create610.mixin.RingCreate610MixinPlugin;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;

/** Self-halting dedicated-server proof for absent and exact Create tuples. */
public final class RingCreate610BootFixture {
    private static final String PROPERTY = "ringworld.createCompatBoot";
    private static int readyTicks;
    private static boolean complete;

    private RingCreate610BootFixture() { }

    public static void tick(MinecraftServer server) {
        if (complete) return;
        String mode = System.getProperty(PROPERTY);
        if (mode == null || server.overworld() == null) return;
        if (RingCreate610TrainGraphFixture.requested()
                && !RingCreate610TrainGraphFixture.complete()) return;
        if (++readyTicks < 20) return;

        try {
            switch (mode) {
                case "absent" -> verifyAbsent();
                case "exact" -> verifyExact(server);
                default -> throw new IllegalStateException("unknown create compatibility boot mode " + mode);
            }
            complete = true;
            RingWorldMod.LOGGER.info(
                    "[create-compat-boot] PASS mode={} appliedServerMixins={} appliedClientMixins={}",
                    mode, serverMixinCount(),
                    RingCreate610MixinPlugin.appliedClientMixinCount());
        } catch (Throwable failure) {
            complete = true;
            RingWorldMod.LOGGER.error("[create-compat-boot] FAIL mode={}", mode, failure);
        } finally {
            server.halt(false);
        }
    }

    private static int serverMixinCount() {
        return RingCreate610TrainGraphFixture.requested()
                ? RingCreate610MixinPlugin.appliedServerMixinCount()
                : RingCreate610MixinPlugin.machineServerMixinCount();
    }

    private static void verifyAbsent() {
        if (ModList.get().isLoaded("create") || ModList.get().isLoaded("flywheel")) {
            throw new IllegalStateException("ordinary compatibility boot unexpectedly loaded Create/Flywheel");
        }
        if (RingCreate610MixinPlugin.exactTupleEnabled()
                || RingCreate610MixinPlugin.appliedServerMixinCount() != 0
                || RingCreate610MixinPlugin.appliedClientMixinCount() != 0) {
            throw new IllegalStateException("optional Create mixins applied without Create");
        }
    }

    private static void verifyExact(MinecraftServer server) {
        requireVersion("create", "6.0.10");
        requireVersion("flywheel", "1.0.6");
        if (!RingCreate610MixinPlugin.exactTupleEnabled()) {
            throw new IllegalStateException("exact Create tuple did not enable its strict mixin config");
        }
        RingCreate610ServerFixture.verify(server.overworld());
        if (RingCreate610TrainGraphFixture.requested()) {
            ensureAllStrictCommonTargetsTransformed();
        }
        int expectedServerMixins = RingCreate610TrainGraphFixture.requested() ? 20 : 4;
        if (RingCreate610TrainGraphFixture.requested()
                && !RingCreate610TrainGraphFixture.passed()) {
            throw new IllegalStateException("native Create train graph fixture failed");
        }
        if (serverMixinCount() != expectedServerMixins) {
            throw new IllegalStateException("expected " + expectedServerMixins
                    + " strict server mixins, observed "
                    + serverMixinCount());
        }
        if (RingCreate610MixinPlugin.appliedClientMixinCount() != 0) {
            throw new IllegalStateException("dedicated server applied client compatibility mixins");
        }
    }

    /**
     * Resolves the two C3 targets not naturally used by the C2 graph fixture so
     * the exact-tuple activation gate proves that all strict common targets
     * transform. Real helper and navigation behavior remains qualified by C3.
     */
    public static void ensureAllStrictCommonTargetsTransformed() {
        if (TrackGraphHelper.class.getName().isEmpty() || Navigation.class.getName().isEmpty()
                || Carriage.class.getName().isEmpty()
                || CarriageBogey.class.getName().isEmpty()
                || Carriage.DimensionalCarriageEntity.class.getName().isEmpty()
                || Train.class.getName().isEmpty()
                || TrackTargetingBlockItem.class.getName().isEmpty()
                || CurvedTrackSelectionPacket.class.getName().isEmpty()) {
            throw new IllegalStateException("Create train graph target resolution failed");
        }
    }

    private static void requireVersion(String modId, String expected) {
        Optional<String> actual = ModList.get().getModContainerById(modId)
                .map(container -> container.getModInfo().getVersion().toString());
        if (!actual.orElse("absent").equals(expected)) {
            throw new IllegalStateException(modId + " version must be " + expected
                    + ", observed " + actual.orElse("absent"));
        }
    }
}
