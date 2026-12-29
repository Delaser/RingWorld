# Orbital title screen

The RingWorld title flies over a fixed High preview of a Large ring. It never opens a save. The camera, star field and rotating ring continue to move while you choose a game action. Window size and GUI scale can change during the flight.

- Use the usual game choices to start or join a world, open Realms or Options, view the credits or quit. The buttons use the game's own actions and availability checks.
- **Mute music** silences the game's menu music on the orbital title. **Unmute music** lets the game resume its normal schedule. This leaves your sound sliders and in-game audio alone.
- **Original menu** returns to the game's full title screen, including extra buttons provided by other mods. Choose **RingWorld menu** in the top left to switch back.

Both choices persist locally in `config/ringworld-menu.properties`. Set `orbital=false` there to start on the original menu. The separate `muted` setting also accepts `true` or `false`. On first use, an existing standalone `config/orbital-menu-muted.txt` supplies the previous mute preference.

For a completely unmodified title, start the game with the JVM argument `-Dringworld.vanillaMenu=true`. That launch skips the preview and both menu controls without changing the saved preference. RingWorld test mode and automated capture runs also bypass the presentation. If another mod replaces the standard set of game actions, RingWorld leaves that layout in place.

## Assets

The preview uses a compact snapshot of RingWorld's 32,768 × 512 terrain, a reconstructed rim and an opening frame from the same renderer. The block lettering, cube planet, shading and procedural sky were created for the RingWorld menu. The logo is the approved Citadel title. The mod ships no title music or game sound files.

A local resource pack can supply the optional sound event `ringworld:music.orbital`. The orbital title uses the usual game music when that event is absent. Switching to the original menu or entering a world stops the optional track.

## In a world

On the RingWorld map, enable **Sky fade** to see stars at altitude or when looking out over a wall. It starts off each session and applies only to the Atmosphere sky. Underwater and special fog effects keep their normal behaviour.

The distant industrial walls show the generated lantern pattern. Trees and later edits can hide the original ground level, so the preview estimates it from nearby terrain to avoid showing a light through a brace. The preview does not edit blocks or regenerate terrain.

Opening Options pauses the camera for up to 20 seconds. Returning within that time resumes the flight. Other destinations release the preview immediately.
