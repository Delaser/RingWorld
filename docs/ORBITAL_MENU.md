# Orbital title screen

The RingWorld title flies over a fixed High preview of a Large ring. It never opens a save. The camera, star field and rotating ring continue to move while you choose a game action. Window size and GUI scale can change during the flight.

- Use the usual game choices to start or join a world, open Realms or Options, view the credits or quit. The buttons use the game's own actions and availability checks.
- **Mute music** silences whichever track is playing on the orbital title. **Unmute music** lets the game resume its normal schedule. This leaves your sound sliders and in-game audio alone.
- **Original menu** returns to the game's full title screen, including extra buttons provided by other mods. Choose **RingWorld menu** in the top left to switch back.

Both choices persist locally in `config/ringworld-menu.properties`. Set `orbital=false` there to start on the original menu. The separate `muted` setting also accepts `true` or `false`. On first use, an existing standalone `config/orbital-menu-muted.txt` supplies the previous mute preference.

For a completely unmodified title, start the game with the JVM argument `-Dringworld.vanillaMenu=true`. That launch skips the preview and both menu controls without changing the saved preference. RingWorld test mode and automated capture runs also bypass the presentation. If another mod replaces the standard set of game actions, RingWorld leaves that layout in place.

## Assets

The preview uses a compact snapshot of RingWorld's 32,768 × 512 terrain, a reconstructed rim and an opening frame from the same renderer. The block lettering, cube planet, shading and procedural sky were created for the RingWorld menu. The logo is the approved [Citadel title](design/citadel-title/). The source build has no bundled soundtrack. When a local asset pack supplies the streamed sound event ringworld:music.orbital, the orbital title selects it through Minecraft's music manager. Without that event it uses the usual menu music. Switching to the original menu or leaving the title stops the orbital track. Both the music and master volume settings still apply.

## Where the mute setting applies

The mute button applies to the orbital title. Minecraft can schedule
its usual menu music while the original title or Options is open.
Returning to a muted orbital title stops that choice and keeps the
saved preference. To mute music across menus, use Minecraft's music slider.

A December 2026 check used the public assets on 26.4.1 Fabric, 1.21.1
NeoForge and 1.20.1 Forge. A sound event listener observed one vanilla
menu request on each of 24 permitted scheduler checks and none on 27
muted checks. All three clients retained mute after a restart. The
tests used a silent output device and master volume zero. They verify
music selection and persistence without assessing listening quality.

## What to expect on first load

The first image matches the opening pose of the moving preview. Opening
Options releases the dynamic GPU texture and pauses the camera. Returning
within 20 seconds resumes the queued flight with its existing terrain.
A longer visit lets the preview expire. Entering a world or choosing the
original title also releases it.

In an earlier 26.4 NeoForge test on a GTX 1080 Ti, the title supplied 2,749 distinct poses in 45.984 seconds
with a 60 FPS cap. The 95th percentile between GUI extractions was
17.53 ms. These timings describe frames prepared by the game. Display
refresh and presentation can differ.

To check the controls, resize the window during the flight, open Options
and return, then switch to the original menu and back. Mute the title,
restart with the same preferences and check that **Unmute music** is
still offered. Launching with the vanilla menu override should leave the
saved preference alone.
