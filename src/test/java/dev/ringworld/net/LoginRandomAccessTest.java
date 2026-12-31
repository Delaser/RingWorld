package dev.ringworld.net;

import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LoginRandomAccessTest {
    @Test void simultaneousDrawsInvokeOnlyTheExistingSourceOncePerCaller() throws Exception {
        var calls = new AtomicInteger();
        var source = (RandomSource) Proxy.newProxyInstance(RandomSource.class.getClassLoader(),
                new Class<?>[]{RandomSource.class}, (proxy, method, args) -> {
                    assertTrue(Thread.holdsLock(proxy));
                    assertEquals("nextInt", method.getName());
                    assertNull(args);
                    return calls.incrementAndGet();
                });
        var threads = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(2);
        try {
            java.util.concurrent.Callable<Integer> draw = () -> {
                start.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return LoginRandomAccess.next(source);
            };
            var a = threads.submit(draw);
            var b = threads.submit(draw);
            assertEquals(3, a.get(10, TimeUnit.SECONDS) + b.get(10, TimeUnit.SECONDS));
            assertEquals(2, calls.get());
        } finally {
            threads.shutdownNow();
        }
    }
}
