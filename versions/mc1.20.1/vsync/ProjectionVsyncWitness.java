import java.io.BufferedReader;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Read-only Windows qualification agent for the packaged Java 17 projection fixture. */
public final class ProjectionVsyncWitness {
    public static void premain(String args, Instrumentation instrumentation) {
        Path log = Path.of(args == null ? "logs/latest.log" : args);
        Thread observer = new Thread(() -> {
            try {
                while (!Files.isRegularFile(log)) Thread.sleep(100);
                try (BufferedReader reader = Files.newBufferedReader(log)) {
                    for (String stage : List.of("tangent", "handoff", "radial-up")) {
                        awaitStage(reader, stage);
                        sample(instrumentation, stage, 1);
                        Thread.sleep(1500);
                        sample(instrumentation, stage, 2);
                    }
                }
            } catch (Exception failure) {
                failure.printStackTrace(System.err);
            }
        }, "RingWorld VSync qualification");
        observer.setDaemon(true);
        observer.start();
    }

    private static void awaitStage(BufferedReader reader, String stage) throws Exception {
        String marker = "[projection-capture] " + stage + " capture armed";
        while (true) {
            String line = reader.readLine();
            if (line == null) Thread.sleep(100);
            else if (line.contains(marker)) return;
        }
    }

    // The WGL interval describes the current native context, so query on the render thread.
    private static void sample(Instrumentation instrumentation, String stage, int sample) throws Exception {
        Class<?> game = Arrays.stream(instrumentation.getAllLoadedClasses())
                .filter(type -> type.getName().equals("net.minecraft.client.Minecraft")
                        || type.getName().equals("net.minecraft.class_310"))
                .findFirst().orElseThrow();
        boolean fabric = game.getName().equals("net.minecraft.class_310");
        Object client = game.getMethod(fabric ? "method_1551" : "m_91087_").invoke(null);
        FutureTask<Void> task = new FutureTask<>(() -> {
            ClassLoader loader = game.getClassLoader();
            Class<?> glfw = loader.loadClass("org.lwjgl.glfw.GLFW");
            long window = (long) glfw.getMethod("glfwGetCurrentContext").invoke(null);
            if (window == 0) throw new IllegalStateException("No current GLFW context");
            int interval = (int) loader.loadClass("org.lwjgl.opengl.WGLEXTSwapControl")
                    .getMethod("wglGetSwapIntervalEXT").invoke(null);
            Object options = game.getField(fabric ? "field_1690" : "f_91066_").get(client);
            Object vsync = options.getClass().getMethod(fabric ? "method_42433" : "m_231817_").invoke(options);
            Object enabled = vsync.getClass().getMethod(fabric ? "method_41753" : "m_231551_").invoke(vsync);
            Object active = game.getMethod(fabric ? "method_1569" : "m_91302_").invoke(client);
            String display = displayInfo(loader, glfw, window);
            Object logger = loader.loadClass("org.slf4j.LoggerFactory").getMethod("getLogger", String.class)
                    .invoke(null, "RingWorldVsyncWitness");
            loader.loadClass("org.slf4j.Logger").getMethod("info", String.class).invoke(logger,
                    "[vsync-witness] " + stage + " sample=" + sample + " option=" + enabled
                            + " interval=" + interval + " active=" + active + " " + display);
            return null;
        });
        ((Executor) client).execute(task);
        task.get(15, TimeUnit.SECONDS);
    }

    private static String displayInfo(ClassLoader loader, Class<?> glfw, long window) throws Exception {
        int[] x = {0}, y = {0}, width = {0}, height = {0};
        var pair = new Class<?>[]{long.class, int[].class, int[].class};
        glfw.getMethod("glfwGetWindowPos", pair).invoke(null, window, x, y);
        glfw.getMethod("glfwGetWindowSize", pair).invoke(null, window, width, height);
        if (width[0] <= 0 || height[0] <= 0) throw new IllegalStateException("Empty game window");
        Object monitors = glfw.getMethod("glfwGetMonitors").invoke(null);
        int count = (int) monitors.getClass().getMethod("limit").invoke(monitors);
        String display = null;
        for (int i = 0; i < count; i++) {
            long monitor = (long) monitors.getClass().getMethod("get", int.class).invoke(monitors, i);
            int[] left = {0}, top = {0};
            glfw.getMethod("glfwGetMonitorPos", pair).invoke(null, monitor, left, top);
            Object mode = glfw.getMethod("glfwGetVideoMode", long.class).invoke(null, monitor);
            int right = left[0] + (int) mode.getClass().getMethod("width").invoke(mode);
            int bottom = top[0] + (int) mode.getClass().getMethod("height").invoke(mode);
            if (x[0] < left[0] || y[0] < top[0] || x[0] + width[0] > right || y[0] + height[0] > bottom) continue;
            if (display != null) throw new IllegalStateException("Ambiguous game monitor");
            Object name = loader.loadClass("org.lwjgl.glfw.GLFWNativeWin32")
                    .getMethod("glfwGetWin32Adapter", long.class).invoke(null, monitor);
            display = "display=" + name + " hz=" + mode.getClass().getMethod("refreshRate").invoke(mode)
                    + " xy=" + x[0] + "," + y[0] + " size=" + width[0] + "x" + height[0];
        }
        if (display == null) throw new IllegalStateException("Window must lie entirely on one monitor");
        return display;
    }
}
