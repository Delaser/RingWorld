package dev.ringworld.platform.fabric;

import dev.ringworld.compat.physics.BodyFlightAdapter;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Link the optional Fabric event callbacks once. No Sable classes are required at launch. */
final class FabricPhysics {
    private FabricPhysics() {}

    static void register() {
        FabricLoader.getInstance().getModContainer("sable").ifPresent(mod ->
                PhysicsPlotAdapter.register(mod.getMetadata().getVersion().getFriendlyString(), FabricPhysics::steps));
    }

    private static void steps(BodyFlightAdapter bodies) throws ReflectiveOperationException {
        var before = bind("Pre", "prePhysicsTick", bodies, "beforeStep");
        var after = bind("Post", "postPhysicsTick", bodies, "afterStep");
        before.run();
        after.run();
    }

    @SuppressWarnings("unchecked")
    private static Runnable bind(String phase, String callback, BodyFlightAdapter bodies, String target)
            throws ReflectiveOperationException {
        String suffix = "Sable" + phase + "PhysicsTickEvent";
        Class<?> listener = BodyFlightAdapter.api("api.event." + suffix);
        Class<?> owner = BodyFlightAdapter.api("fabric.event.Fabric" + suffix);
        var system = BodyFlightAdapter.api("sublevel.system.SubLevelPhysicsSystem");
        var lookup = MethodHandles.publicLookup();
        var signature = MethodType.methodType(void.class, system, double.class);
        lookup.findVirtual(listener, callback, signature);
        var handler = lookup.findVirtual(BodyFlightAdapter.class, target,
                MethodType.methodType(void.class, Object.class, double.class)).bindTo(bodies);
        var type = owner.getField("EVENT");
        if (type.getType() != Event.class || !java.lang.reflect.Modifier.isStatic(type.getModifiers()))
            throw new NoSuchFieldException(owner.getName() + ".EVENT");
        Event<Object> event = (Event<Object>) type.get(null);
        if (event == null || !listener.isInstance(event.invoker()))
            throw new NoSuchFieldException("Missing " + callback + " on " + owner.getName());
        Object proxy = MethodHandleProxies.asInterfaceInstance(listener, handler.asType(signature));
        return () -> event.register(proxy);
    }
}
