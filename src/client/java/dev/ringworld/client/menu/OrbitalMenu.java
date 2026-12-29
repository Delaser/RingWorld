package dev.ringworld.client.menu;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.RingMinecraftClientAccess;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.Musics;
import net.minecraft.sounds.SoundEvent;

/** Keep the game's own actions, availability checks, parent screen and narration. */
public final class OrbitalMenu {
    private static final Identifier TITLE_EVENT =
            Identifier.fromNamespaceAndPath("ringworld", "music.orbital");
    private static final Music THEME = new Music(Holder.direct(
            SoundEvent.createVariableRangeEvent(TITLE_EVENT)), 0, 0, true);

    private static Path directory;
    private static MenuPreferences settings;
    private static OrbitalMenu active;
    private final Entry[] rows = new Entry[Orbit.KEYS.length];
    private boolean openingOptions;
    int choice = -1;

    void press(int index, Runnable action) {
        openingOptions = "menu.options".equals(Orbit.KEYS[index]);
        try {
            action.run();
        } finally {
            openingOptions = false;
        }
    }

    private OrbitalMenu() {}

    public static void initialize(Path config, boolean testMode) {
        if (MenuPreferences.bypass(System.getProperties(), testMode)) return;
        directory = config;
        try {
            settings = MenuPreferences.read(config);
        } catch (IOException | IllegalArgumentException e) {
            RingWorldMod.LOGGER.warn("Cannot read title preferences, leaving the original menu available", e);
            settings = new MenuPreferences(false, false);
        }
        if (settings.orbital()) MenuAtlas.preload();
    }

    private static void remember(MenuPreferences next) {
        settings = next;
        try {
            next.write(directory);
        } catch (IOException e) {
            RingWorldMod.LOGGER.warn("Cannot save title preferences", e);
        }
    }

    static boolean muted() { return settings.muted(); }

    static void toggleMute() {
        remember(new MenuPreferences(settings.orbital(), !muted()));
        if (muted()) stopTitleMusic();
    }

    private static void stopTitleMusic() {
        var music = Minecraft.getInstance().getMusicManager();
        music.stopPlaying(THEME);
        music.stopPlaying(Musics.MENU);
    }

    /** Vanilla schedules and streams the event. An absent resource leaves its normal choice intact. */
    public static Music titleMusic(Minecraft client) {
        if (active == null || client.level != null || muted()
                || !(RingMinecraftClientAccess.screen(client) instanceof TitleScreen)) return null;
        return client.getSoundManager().getSoundEvent(TITLE_EVENT) == null ? null : THEME;
    }

    static void toggle() {
        remember(new MenuPreferences(!settings.orbital(), muted()));
        RingMinecraftClientAccess.setScreen(Minecraft.getInstance(), new TitleScreen(false));
    }

    public static boolean suppressMusic() {
        if (settings == null) return false;
        MenuAtlas.expirePause();
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) {
            MenuAtlas.discardPreload();
            return false;
        }
        return active != null && muted() && RingMinecraftClientAccess.screen(client) instanceof TitleScreen;
    }

    public static OrbitalMenu install(int width, int height, List<? extends GuiEventListener> children,
                                      Runnable clear, Consumer<Button> add) {
        Minecraft client = Minecraft.getInstance();
        if (settings == null) return null;
        if (client.level != null || client.isDemo()) {
            MenuAtlas.discardPreload();
            return null;
        }
        if (!settings.orbital()) {
            MenuAtlas.discardPreload();
            add.accept(new MenuControl(6, 6, 96, MenuControl.Kind.RETURN));
            return null;
        }

        Button[] originals = new Button[Orbit.KEYS.length];
        for (var child : children) {
            if (!(child instanceof Button button)) continue;
            for (int i = 0; i < originals.length; i++) {
                if (button.getMessage().getString().equals(Component.translatable(Orbit.KEYS[i]).getString())) {
                    originals[i] = button;
                }
            }
        }
        // Some editions append the copyright notice to the credits button.
        if (originals[4] == null) {
            for (var child : children) if (child instanceof PlainTextButton credits) {
                originals[4] = credits;
                break;
            }
        }
        for (Button original : originals) {
            if (original == null) {
                MenuAtlas.discardPreload();
                return null;
            }
        }
        // Keep the original action list intact if the loader cannot install the textures.
        try {
            MenuAtlas.enter(width, height);
        } catch (RuntimeException e) {
            MenuAtlas.release();
            RingWorldMod.LOGGER.warn("Could not initialize the orbital preview, keeping the original menu", e);
            return null;
        }
        clear.run();
        var menu = new OrbitalMenu();
        float s = Orbit.scale(width, height);
        int rowWidth = Math.round(465 * s), rowHeight = Math.round(72 * s);
        for (int i = 0; i < menu.rows.length; i++) {
            int y = Math.round((height - 26) * .5f + (-100 + i * 76) * s);
            var entry = new Entry((width - rowWidth) / 2, y - rowHeight / 2, rowWidth, rowHeight,
                    originals[i], i, s, menu);
            menu.rows[i] = entry;
            add.accept(entry);
        }
        int y = height - 26;
        int cell = Math.min(98, (width - 18) / 2);
        add.accept(new MenuControl(6, y, cell, MenuControl.Kind.MUSIC));
        add.accept(new MenuControl(width - 6 - cell, y, cell, MenuControl.Kind.ORIGINAL));
        if (muted()) stopTitleMusic();
        active = menu;
        return menu;
    }

    public void draw(GuiGraphicsExtractor graphics, int width, int height, int x, int y) {
        // A child screen can return the same initialized parent without running init again.
        if (active != this) {
            active = this;
            MenuAtlas.enter(width, height);
            if (muted()) stopTitleMusic();
        }
        Orbit.draw(graphics, width, height);
        boolean keyboard = Minecraft.getInstance().getLastInputType().isKeyboard();
        choice = -1;
        for (int i = 0; i < rows.length; i++) {
            Entry row = rows[i];
            if (row.active && MenuReturn.selected(keyboard, row.isFocused(), row.isMouseOver(x, y))) choice = i;
        }
    }

    public void leave() {
        if (active == this) {
            active = null;
            Minecraft.getInstance().getMusicManager().stopPlaying(THEME);
            if (openingOptions) MenuAtlas.pauseForOptions();
            else MenuAtlas.release();
        }
    }
}
