package dev.ringworld.compat.physics;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BodyFlightAdapterTest {
    public static final class ClientOnly {}

    public static final class MixedApi {
        public ClientOnly clientLevel() { return null; }
        public List<Integer> bodies() { return List.of(17); }
        public static List<Integer> staticBodies() { throw new AssertionError(); }
    }

    // Model a dedicated server. The game provider is present, one unrelated
    // method names a class that is deliberately missing from this loader.
    private static Class<?> serverApi() throws IOException {
        var name = MixedApi.class.getName();
        try (var in = MixedApi.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            byte[] bytes = Objects.requireNonNull(in).readAllBytes();
            return new ClassLoader(null) {
                Class<?> define() { return defineClass(name, bytes, 0, bytes.length); }
            }.define();
        }
    }

    @Test
    void unrelatedClientMethodsDoNotPreventDedicatedServerBinding() throws Throwable {
        Class<?> api = serverApi();
        assertThrows(NoClassDefFoundError.class, () -> api.getMethod("bodies"));
        var getter = BodyFlightAdapter.getter(api, "bodies", List.class);
        assertEquals(List.of(17), getter.invoke(api.getConstructor().newInstance()));
    }

    @Test
    void explicitCovariantReturnIsAllowedButUnrelatedOrStaticSignaturesAreRejected() throws Throwable {
        var getter = BodyFlightAdapter.getter(MixedApi.class, "bodies", Iterable.class, List.class);
        assertEquals(List.of(17), getter.invoke(new MixedApi()));
        assertThrows(ReflectiveOperationException.class, () ->
                BodyFlightAdapter.getter(MixedApi.class, "bodies", int.class, String.class));
        assertThrows(ReflectiveOperationException.class, () ->
                BodyFlightAdapter.getter(MixedApi.class, "staticBodies", List.class));
    }
}
