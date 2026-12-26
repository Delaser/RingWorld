package dev.ringworld.platform.neoforge;

import dev.ringworld.compat.physics.BodyFlightAdapter;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import net.neoforged.bus.api.Event;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Consumer;

/** Extract the physics system from the loader event and keep simulation policy shared. */
final class NeoForgePhysics {
    private NeoForgePhysics() {}

    static void register() {
        ModList.get().getModContainerById("sable").ifPresent(mod ->
                PhysicsPlotAdapter.register(mod.getModInfo().getVersion().toString(), NeoForgePhysics::steps));
    }

    private static void steps(BodyFlightAdapter bodies) throws ReflectiveOperationException {
        var before = BodyFlightAdapter.api("neoforge.event.ForgeSablePrePhysicsTickEvent").asSubclass(Event.class);
        var after = BodyFlightAdapter.api("neoforge.event.ForgeSablePostPhysicsTickEvent").asSubclass(Event.class);
        var pre = bind(before, bodies, true);
        var post = bind(after, bodies, false);
        pre.run();
        post.run();
    }

    private static <T extends Event> Runnable bind(Class<T> type, BodyFlightAdapter bodies, boolean before)
            throws ReflectiveOperationException {
        var lookup = MethodHandles.publicLookup();
        var system = lookup.findVirtual(type, "getPhysicsSystem",
                MethodType.methodType(BodyFlightAdapter.api("sublevel.system.SubLevelPhysicsSystem")));
        var step = before ? lookup.findVirtual(type, "getTimeStep", MethodType.methodType(double.class)) : null;
        Consumer<T> handler = event -> {
            try {
                if (before) bodies.beforeStep(system.invoke(event), (double) step.invoke(event));
                else bodies.afterStep(system.invoke(event), 0);
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable failure) {
                throw new IllegalStateException("Cannot read physics step", failure);
            }
        };
        return () -> NeoForge.EVENT_BUS.addListener(type, handler);
    }
}
