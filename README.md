# Termux Full

An unofficial, multi-session terminal for Android 5.0 and 5.1 phones with little memory. One signed APK is published:

| | **Termux Full** |
|---|---|
| APK | [Termux-Full.apk](https://github.com/JubairZ/termux-lite/releases/latest/download/Termux-Full.apk) |
| Version | 1.0.0 |
| Size | about 17.7 MiB |
| Shell | Termux bash with `pkg` and `apt` |
| Installed size | about 40 MB |
| Permissions | Internet, read/write storage, foreground service, wake lock, vibrate |
| Package | `com.lshell` |

Termux Full uses the package name `com.lshell`, so it can be installed beside official Termux. The bundled ARMv7 bootstrap is relocated at build time from `/data/data/com.termux/files` to `/data/data/com.lshell/files` with a same-length binary patch, keeping `bash`, `pkg` and `apt` working. An apt hook rewrites downloaded repository packages to the same `/data/data/com.lshell` prefix before dpkg unpacks them, so packages installed with `pkg` or `apt` keep working. Packages downloaded manually and passed straight to `dpkg` are not rewritten. The APK uses the same signing key as earlier releases, but a different key from official Termux.

The APK contains ARMv7, ARM64, x86 and x86-64 terminal libraries, while the Full bootstrap is ARMv7 only. It is intended for 32-bit ARM phones.

## Use

Termux Full extracts about 2,300 files on first launch. Wait for "Setting up Termux packages…" to finish, then try:

```sh
pkg update
pkg upgrade
pkg install nano
```

Android 5 package support comes from the `bootstrap-2025.04.04-r+apt.android-5` archive. Some current packages may require a newer Android release.

The bootstrap's `science` and `game` repositories are removed during setup because their signing keys expired. The main repository stays enabled and `pkg update` completes without signature errors.

## Sessions

Termux Full keeps up to eight terminal sessions alive at once. Leaving the app with Back or Home does not stop them; a low-priority foreground notification keeps them running.

- Swipe in from the left edge or choose **More… → Sessions** to open the sessions drawer.
- Tap a session to switch to it. Long-press a session to **Rename** it or **Close session**.
- **New session** starts another login shell. Long-press it to give the session a custom name. **Failsafe** starts a fallback `/system/bin/sh` session without the bootstrap environment, useful for repairs.
- **Keyboard** toggles the soft keyboard; **Close** closes the drawer. Back also closes the drawer.
- When a shell exits with status 0 or 130 (for example `exit` or Ctrl+D), its session is removed. If it was the last session, the app closes. A session that ends with another exit code stays listed in the drawer until you press Enter or close it.
- The notification shows the number of running sessions and has **New session** and **Exit** actions. **Exit** in the app or notification stops every session, removes the notification and closes the app.

## Long-press menu

Long-press the terminal to select text and show **Copy**, **Paste** and **More…**. Tap **More…** for:

- **Sessions** — open the sessions drawer.
- **Select URL** — tap a listed URL to copy it; long-press a URL to open it in the browser.
- **Select all and share** — share the terminal transcript (up to 100,000 characters).
- **Reset terminal** — reset the terminal emulator state.
- **Kill process** — stop the running shell process group.
- **Terminal details** — fonts, colors, wallpaper, behavior and properties.
- **Storage access** — request storage permission or open the app's system settings page.
- **Keep screen on** — toggle the screen timeout override.
- **About & help** — version, shortcuts and gesture summary.
- **Exit** — confirm, then stop all sessions, remove the notification and close the app.

## Terminal details and customization

Open **More… → Terminal details** for live controls. Changes apply immediately and are saved for the next launch.

### Text size

Use the 9–28 sp slider or **A−** / **A+**, pinch the terminal, or press Ctrl+Alt+Plus / Ctrl+Alt+Minus. The text size is persisted.

### Terminal font

Choose a TrueType or OpenType font (up to 8 MiB) from Android's file picker. A preview and the current source are shown. The font is copied to `~/.termux/font.ttf` and used as the terminal's monospace font; **Reset** deletes it and returns to system monospace. Invalid files leave the previous font active.

### Bangla font

The bundled **Noto Sans Bengali** font shapes Bengali text. **Choose TTF/OTF** imports another Unicode Bangla font (up to 4 MiB) that contains OpenType `GSUB` Bengali shaping rules (`beng` or `bng2`). A preview is shown, and the private copy stays active after restart. **Reset** returns to Noto Sans Bengali. This shaping font is independent of the terminal monospace font. Legacy Bijoy-encoded text still needs conversion to Unicode.

Bangla words are drawn together so vowel signs and conjuncts such as `কি`, `শিক্ষা` and `যুক্তাক্ষর` can join. The shell still uses a fixed grid; a line break, color change or cursor inside a syllable can interrupt shaping. For a visual check, display [tests/bn.txt](tests/bn.txt). English commands keep the terminal monospace font.

### Colors and themes

The theme section shows the current theme name, background/foreground/cursor swatches and all 16 ANSI colors. Ten built-in themes are included: Midnight (default), Termux Classic, AMOLED Black, Solarized Dark, Dracula, Nord, Gruvbox Dark, One Dark, Light and High Contrast.

- **Choose theme** applies a preset to every session, including new sessions.
- **Quick hex colors** edits background, foreground and cursor with `#RGB` or `#RRGGBB` values.
- **Edit colors.properties** edits the full file (`foreground`, `background`, `cursor`, `color0`–`color255`).
- **Import file** loads a `colors.properties` up to 256 KiB.
- **Copy colors.properties** copies the current scheme to the clipboard.
- **Reset colors** deletes the custom file and returns to Midnight.

Custom colors live at `~/.termux/colors.properties`. Invalid files are ignored with a message and fall back to the default scheme.

### Wallpaper

Choose a JPEG, PNG or WebP image up to 10 MiB from Android's file picker. The image is downscaled, converted, stored privately in the app's files directory and never modifies the original. The dialog includes a live preview.

- **Fit**: Cover, Contain, Stretch, Tile or Center.
- **Opacity**: 0–100%.
- **Dark overlay**: 0–95%, keeping terminal text readable.
- **Blur wallpaper**: computes a downscaled blurred copy in the background.
- **Remove** deletes the stored image. **Reset adjustments** restores Cover, 100% opacity, 35% overlay and blur off.

While a wallpaper is active, the terminal becomes transparent so the image shows through the theme background. Without a wallpaper the terminal stays opaque with the theme background.

### Behavior and margins

Toggles in Terminal details edit `~/.termux/termux.properties`:

- **Show extra keys bar** — show or hide the bar; long-press **KBD** also toggles it.
- **Bell** — cycle `vibrate` (default, throttled), `beep` (bundled sound) or `ignore`.
- **Back key sends Escape** — `back-key = escape` or `back`.
- **Cursor blink** — `terminal-cursor-blink`.
- **Fullscreen** — hide the status bar (`fullscreen`).
- **Black UI chrome** — use pure black around the terminal (`use-black-ui`).
- **Hide soft keyboard on startup** — `hide-soft-keyboard-on-startup`.
- **Keep screen on** — screen timeout override.
- **Horizontal / vertical margins** — 0–32 dp sliders (`terminal-margin-horizontal`, `terminal-margin-vertical`).

**Shortcuts & properties help** shows the full gesture and shortcut reference. **Edit termux.properties** edits the raw file. In the shell, run `termux-reload-settings` after editing files by hand; it reloads extra keys, colors (including `~/.termux/colors.properties`), fonts (`~/.termux/font.ttf` and the private Bangla font), margins, fullscreen and behavior settings.

## Extra keys and keyboard shortcuts

Termux Full shows two rows of Termux-style extra keys above the keyboard:

```text
ESC  /  PGUP  TAB  ALT  KBD  UP  HOME  END
CTRL ENTER PGDN INS DEL LEFT DOWN RIGHT BKSP
```

- **CTRL**, **ALT** and **FN** (add `FN` to the layout, or `FUNCTION` as an alias) are one-shot modifiers for the next key.
- **KBD** toggles the soft keyboard; long-press it toggles the extra-keys bar.
- Swipe up on `/` or `-` for `\` or `|`. Hold an arrow key to repeat it.
- With **FN**: `w/a/s/d` arrows, `p/n` PageUp/PageDown, `t` Tab, `i` Insert, `h` `~`, `u` `_`, `l` `|`, `1`–`9` F1–F9, `0` F10, `e` Esc, `.` Ctrl+\, `b/f/x` Alt+B/F/X, `v` volume panel, `q`/`k` toggle extra keys.
- On non-alphabetic keyboards, Volume Down acts as CTRL and Volume Up as FN.
- Ctrl+Alt shortcuts: `n`/`p` or Down/Up next/previous session, `c` new session, `r` rename, `1`–`9` jump to session, `u` URLs, `v` paste, `m` context menu, `k` keyboard, `+`/`-` text size, Right opens the sessions drawer, Left closes it.
- Customize `shortcut.create-session`, `shortcut.next-session`, `shortcut.previous-session` and `shortcut.rename-session` with values such as `ctrl+n`.

The layout comes from `~/.termux/termux.properties`. In Termux Full the file lives at `/data/data/com.lshell/files/home/.termux/termux.properties`. It is created on first launch with the defaults above and comments for all supported keys:

```text
extra-keys = [['ESC','/','PGUP','TAB','ALT','KEYBOARD','UP','HOME','END'],['CTRL','ENTER','PGDN','INS','DEL','LEFT','DOWN','RIGHT','BACKSPACE']]
```

Rows may contain any number of keys, up to four rows; the bar height follows the number of rows. Edit the file, then run `termux-reload-settings` or restart the app. The same file can be edited from **More… → Terminal details → Edit termux.properties**.

## Base Termux commands and intents

The commands bundled in the bootstrap also talk to this app:

- `termux-reload-settings` reloads `~/.termux/termux.properties`, `~/.termux/colors.properties` and fonts.
- `termux-setup-storage` requests storage access (Android 6+) or creates the `~/storage` links.
- `termux-open file-or-url` opens a file or link in another app. `termux-open --send file` shares it, using the app's private FileProvider for local files.
- `termux-wake-lock` and `termux-wake-unlock` hold or release a partial wake lock while long commands run.

Termux Full also registers as an Android share/open target for URLs, text and common file types:

- Shared URLs are passed to `~/bin/termux-url-opener` when that script exists. If it does not exist, the app offers to open web URLs in the browser.
- Shared or opened files (up to 200 MiB) and shared text are saved under `~/downloads` after confirming the file name. If `~/bin/termux-file-editor` exists, it is started in a new terminal session with the saved path; otherwise the app shows the path and offers to open the terminal.
- The app also accepts `execute_script`, `execute_args` and `execute_cwd` extras to start a script in a new named terminal session.

## Storage and permissions

On first launch the app links shared storage under `~/storage`:

```text
~/storage/shared      /storage/emulated/0
~/storage/downloads   Download
~/storage/dcim        DCIM
~/storage/pictures    Pictures
~/storage/music       Music
~/storage/movies      Movies
~/storage/documents   Documents
```

On Android 6.0 and newer, allow the storage permission when prompted. If it was denied, open **More… → Storage access** (long-press the terminal); if Android no longer shows the prompt, that item opens the app's system settings page. On Android 5.0–5.2 permissions are granted during installation.

The manifest requests six permissions: `INTERNET`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `FOREGROUND_SERVICE`, `WAKE_LOCK` and `VIBRATE`. The vibrate permission is used by the default terminal bell.

## Build

In GitHub Actions select **Build Termux Full → Run workflow**. The artifact contains the signed Full APK, the matching source archive and SHA-256 checksums. The workflow checks the minimum Android version, all six permissions, declared activities/services/receivers/provider, APK alignment, signing, all four native libraries, the relocated bootstrap asset and the size limits (Full APK under 20,000,000 bytes).

For a local build use Linux x86-64, JDK 17, Python 3, zip, unzip, OpenSSL and Android SDK Build Tools 35.0.0 on `PATH`. Set `ANDROID_HOME` to an SDK with platform 28 and `ANDROID_NDK_HOME` to the NDK r25c directory.

```sh
bash build.sh full   # build/Termux-Full.apk
```

The Full build downloads the bootstrap once from the Termux packages release, verifies its SHA-256, then runs `patch-bootstrap.py` to relocate the embedded package prefix and install the apt package-relocation hook before packaging. The source tree still contains the optional `lite` target (`com.termux.lite`), but releases publish only the Full APK.

The first build creates a signing key and password under `~/.local/share/termux-lite/`. Back them up privately for upgrades. CI uses the repository secrets `LITE_KEYSTORE` (base64 PKCS12) and `LITE_PASSWORD` on main. Pull requests and unconfigured forks generate temporary keys. Android requires the same signer for in-place upgrades.

Earlier 1.0.0 builds were checked on Android 5.0.2 with Bangla text, wallpaper import, `pkg update`, `pkg install` and `bash`. The expanded multi-session, theme, font, wallpaper and sharing build is covered by compilation, APK/manifest checks, host-side bootstrap relocation tests and review against Termux v0.73, but has not been run on an Android 5 device in this environment; Android 5 emulation was not available.

## Source and license

GPL version 3. See [COPYING](COPYING). The terminal modules in `vendor/` come from [Termux v0.73](https://github.com/termux/termux-app/tree/v0.73), including code from Terminal Emulator for Android under [Apache 2.0](vendor/Apache-2.0). See [upstream licensing](vendor/LICENSE.md).

The Full bootstrap is built from [termux-packages](https://github.com/termux/termux-packages), whose build recipes and source URLs cover the included packages. The bootstrap archive comes from the `bootstrap-2025.04.04-r+apt.android-5` release and is relocated to the app's package prefix by `patch-bootstrap.py`, which is part of the corresponding source.

Version 1.0.0 includes Bangla run shaping, a 512-row terminal buffer, clipboard writes restricted to user selection, a shell PID guard, a JNI local-reference fix, a two-row extra-key bar with `termux.properties` reload support, removal of the expired bootstrap repositories, runtime storage permission handling, `~/storage` links, a foreground session notification with session count and New session/Exit actions, and multi-session management for up to eight sessions with a left-edge sessions drawer. A long-press selection menu provides **Copy**, **Paste** and **More…** (**Sessions**, **Select URL**, **Select all and share**, **Reset terminal**, **Kill process**, **Terminal details**, **Storage access**, **Keep screen on**, **About & help** and **Exit**). Terminal details includes text size, custom terminal and Bangla fonts, ten color themes plus `colors.properties` editing/import, wallpaper fit/opacity/overlay/blur controls, behavior toggles, margins and a raw properties editor. The `termux-reload-settings`, `termux-setup-storage`, `termux-open` and `termux-wake-lock`/`termux-wake-unlock` commands are wired to the app, and Android share/open intents reach `termux-url-opener` and `termux-file-editor`. The launcher, session drawer, customization UI, bootstrap installer, prefix patch and build scripts are specific to this project.

[Noto Sans Bengali Regular](https://github.com/notofonts/noto-fonts/tree/main/unhinted/ttf/NotoSansBengali) is bundled unmodified under the [SIL Open Font License 1.1](assets/OFL.txt).
