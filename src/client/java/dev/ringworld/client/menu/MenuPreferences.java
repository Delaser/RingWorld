package dev.ringworld.client.menu;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/** Local title preferences. Never write these into world settings or sound categories. */
record MenuPreferences(boolean orbital, boolean muted) {
    private static final String FILE = "ringworld-menu.properties";

    static MenuPreferences read(Path directory) throws IOException {
        var path = directory.resolve(FILE);
        var values = new Properties();
        if (Files.isRegularFile(path)) {
            try (var reader = Files.newBufferedReader(path)) {
                values.load(reader);
            }
        } else {
            // Read the original standalone preference once, without changing its file.
            var old = directory.resolve("orbital-menu-muted.txt");
            if (Files.isRegularFile(old)) values.setProperty("muted", Files.readString(old).strip());
        }
        return new MenuPreferences(Boolean.parseBoolean(values.getProperty("orbital", "true")),
                Boolean.parseBoolean(values.getProperty("muted", "false")));
    }

    void write(Path directory) throws IOException {
        Files.createDirectories(directory);
        var file = directory.resolve(FILE);
        var draft = Files.createTempFile(directory, FILE, ".tmp");
        try {
            Files.writeString(draft, "orbital=" + orbital + "\nmuted=" + muted + "\n");
            try {
                Files.move(draft, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(draft, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(draft);
        }
    }

    static boolean bypass(Properties flags, boolean testMode) {
        if (testMode || Boolean.parseBoolean(flags.getProperty("ringworld.vanillaMenu"))) return true;
        for (String key : flags.stringPropertyNames()) {
            if (!key.startsWith("ringworld.")) continue;
            String value = flags.getProperty(key);
            if (value.isBlank() || "false".equalsIgnoreCase(value)) continue;
            if (key.startsWith("ringworld.capture") || key.contains("Capture")
                    || key.contains("Test") || key.startsWith("ringworld.test")
                    || key.startsWith("ringworld.layoutSwitch") || key.startsWith("ringworld.fidelityGallery")
                    || key.startsWith("ringworld.distortionTrial") || key.startsWith("ringworld.productionLifecycle")
                    || key.equals("ringworld.floatingStructureReview")) return true;
        }
        return false;
    }
}
