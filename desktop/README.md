# Emerald Garden for a computer

The Windows and Linux versions are the same app: the Kotlin files in `app/src/main/kotlin` are compiled again, unchanged, and always use the layout for one screen. What Android gives them there comes from here:

- `src/main/java/android` and `src/main/java/desktop`: a small `android.*` layer with only what the app uses. It lays out and draws the menus with [Skija](https://github.com/HumbleUI/Skija) in one OpenGL window from [LWJGL](https://www.lwjgl.org).
- `src/main/kotlin/desktop`: `Platform.kt` in place of the Android one, for what differs, such as the keys and where updates come from.
- `native`: sound, the program that starts Java, and small stand-ins for the Android headers that our C code includes. `app/src/main/cpp`, `garden/` and `gba/` are shared too, with `EG_DESKTOP` where they differ.

A level, the Chao Garden and the Tiny Chao Garden each run in a process of their own, as on Android, and take over the place of the window. If one of them stops, the menu is still there.

The player's files are in `%LOCALAPPDATA%\Emerald Garden`, on Linux in `~/.local/share/emerald-garden`.

Files are chosen in the app itself (`Picker.kt`), which also works with a controller. Behind its **Windows picker** button is the dialog of Windows, a process of its own too (`"Emerald Garden.exe" --pick`), so that what other programs add to it cannot end the app.

## Build it

On Linux: `tools/build-garden.sh` once, for the submodules of Dolphin, then

    ANDROID_HOME=/path/to/sdk tools/build-windows.sh

makes `build/windows/Emerald Garden` and a ZIP of it. `tools/build-windows.sh menus` builds only the menus again.

`tools/build-linux.sh` does the same for Linux and the Steam Deck, with GCC and into a `.tar.gz`. With `GAMESCOPE_WAYLAND_DISPLAY` set, the app behaves as in Steam's Gaming Mode.

## Try it without a hand on the keyboard

`-Deg.remote=FOLDER` as the first word after the program lets a script write lines into the file `do` in that folder: `tap X Y`, `key CODE`, `wait MS`, `shot FILE.png`, `size W H`, `close`. `-Deg.home=FOLDER` keeps the files elsewhere, and `-Deg.console=1` writes the log to the console.
