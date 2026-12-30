<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png" alt="Zeal logo" width="180" height="180">
</p>

<h1 align="center">Zeal</h1>

<p align="center"><strong>Run Android GSIs on an unrooted phone, with a floating control bar over the guest.</strong></p>

<p align="center"><a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-blue.svg" alt="License: GPL-3.0"></a></p>

Zeal is an Android app (`com.zeal.app`) that boots plain Android GSIs inside a normal app on a stock, unrooted phone. It keeps several guest instances with their own storage, RAM, display settings and logs. While a guest is running, a floating side control bar sits over the guest display and sends keys, volume and navigation controls into the guest. Zeal is written for the stock OnePlus 15 (arm64) and is experimental.

## How Zeal differs from anYemu and Wayondroid

Zeal is a fork of [anYemu](https://github.com/lwar780/anYemu) by lwar780, which itself builds on [Wayondroid](https://github.com/yoro1836/wayondroid) by yoro1836. Zeal keeps the rootless engine and adds:

- **Plain GSI import.** On the ROMs screen, open **GSI box** and pick a plain `system.img` plus an optional `vendor.img` (or a Waydroid vendor `.zip`). Add the manifest fields in the dialog or import a manifest file, and Zeal packs a `.vrom` box. A raw **Import system.img** path imports a single system image. No adapted Waydroid-only box is needed.
- **Vendor pairing rules checked before packing and before start.** A GSI box needs a matching Waydroid MAINLINE vendor image, not an OEM vendor image. Both the system image and the vendor image must be **arm64 only**. The vendor must be a **Waydroid MAINLINE** style vendor. The GSI API level must equal the vendor API level, or be **one level newer** with the same major version, and the **manifest API level must match the system image**. A refused pair leaves no box behind; a box without a valid pairing record is refused at start. See [docs/gsi-box.md](docs/gsi-box.md).
- **Download manager.** A built-in downloader fetches the official Waydroid arm64 system and vendor zips for the one-tap LineageOS 20 entry and for ROMs in the catalog. Downloads run one at a time in a queue, with pause, resume, retry, space checks and saved state. See the queue in **Settings → Downloads** and [docs/download-manager.md](docs/download-manager.md).
- **Per-instance controls.** Each instance has its own RAM, storage size, frame rate, resolution, system properties, extra system image replacement and diagnostics log. Instances can be started, stopped and restarted, and the home list shows state (Running / Stopped / Starting / Failed), box name, RAM and disk with a clear Start or Open action.
- **Material 3 Expressive UI.** The app uses Material 3 Expressive from `material3` 1.5.0 with expressive type, colour roles, shapes and motion. It has light and dark themes and uses dynamic wallpaper colour when Android provides it. Home, instance detail, GSI import dialogs, Downloads, Settings, Limits and logs are restyled.
- **Side control bar.** While a guest runs, a small tab sits on the left or right screen edge. Drag it up or down, tap it to spring open a panel with Power, Volume up, Volume down, Back, Home, Recents, Zeal settings and an Edge button to move it to the other side. The bar slides out and fades in with a real spring (`Animatable` with spring damping). It does not block guest taps when collapsed. Tab side, tab position and open state are saved across restarts. See [docs/controls.md](docs/controls.md).

The root mode engine and the GSI bridge overlay from the earlier work are still in the tree. Pairing, download queue and concurrency logic are unchanged by the UI work.

## Install and use Zeal

Zeal is published as **debug builds** on the [Releases](https://github.com/skoped/Zeal/releases) page. Download the latest `Zeal-debug-arm64.apk` from the newest `build-N` release and install it. This is a debug build for testing, not a polished store build. It is arm64 only and needs Android 8.0 or newer (the engine has only been tested on newer Android, and is written for the OnePlus 15). Free RAM and storage are needed: the guest is a whole Android, and each instance uses about twice the ROM size on disk.

1. **Install the APK.** Open `Zeal-debug-arm64.apk` on the phone and allow install from that app when Android asks.
2. **Get a guest image.**
   - **Use the built-in downloader:** open **Get Android**, choose **LineageOS 20** and tap **Download & Install**. Zeal downloads the official Waydroid arm64 system and vendor images, verifies them, packs a ready `.vrom` and imports it. Other catalog entries link to **ROMs** or need an imported box. The download queue is in **Settings → Downloads**.
   - **Or import your own GSI box:** get a plain arm64 GSI `system.img` (for example an AOSP or LineageOS GSI) and a Waydroid MAINLINE arm64 `vendor.img` (or vendor `.zip`). On **ROMs**, tap **GSI box**. Pick the system image and the vendor image. Fill in the name, Android version, API level, ABI `arm64-v8a` and optional description, or import a manifest file. Tap **Import**. Zeal checks the pairing rules before it writes the box.
3. **Pair the vendor image.** Pairing happens in the **GSI box** dialog (step 2). The vendor must be a Waydroid MAINLINE arm64 image and must follow the API and manifest rules above. The one-tap LineageOS 20 download pairs its vendor automatically. A box without a vendor pairing record cannot start.
4. **Start an instance.** From the home screen, create an instance from the imported ROM (or use **New Instance**) and set RAM, storage, frame rate and resolution. Tap **Start** on the instance row, then **Open** when it is running. The first boot extracts the images and compiles the apps, so it takes minutes; later boots are faster. Once the guest is visible, tap the edge tab to open the floating control bar.

## Known limits

These limits are listed in [LIMITS.md](LIMITS.md) and in the in-app **Settings → Limits** page:

- **No `netd` networking.** The guest network daemon does not work as-is without root. A guest may have no network or only partial network. A ROM-side patch may be needed for reliable networking.
- **No FUSE.** Shared storage between the guest and the phone is limited. The guest cannot see host folders like a normal Android device.
- **No 32-bit apps.** The guest is arm64 only. An app must have an arm64 build to install or run in the guest.
- **No snapshots or app icons.** Snapshots are not supported yet, so every start is a cold boot. App icons are not supported yet and may be blank.
- **GPU support is experimental.** It needs a Vulkan driver that can draw the whole display, and CPU rendering is not available as a fallback. A failure can show a black or frozen display, or the GPU host process can stop the guest.
- **One guest at a time in practice.** The engine runs one guest at a time. A second start waits in a queue until the first guest stops. See [docs/instance-concurrency.md](docs/instance-concurrency.md).
- **16 KB page kernels break 4 KB guests.** The guest page size must match the phone kernel page size. The OnePlus 15 has a 4 KB kernel.
- **Two guests at once have never been tested on a phone.** The queue exists, but running two guests together is untested ground.
- **No GSI boot has been verified on a real phone yet.** A stock GSI may fail to boot or stop at any stage. Zeal tries to log the failed stage. Treat any GSI boot as an experiment.

Android can also kill guest child processes with its phantom process killer. See [LIMITS.md](LIMITS.md) for the `adb` command that turns that monitor off.

## Credits

Zeal builds on the work of these projects and developers:

- **anYemu by lwar780** ([lwar780/anYemu](https://github.com/lwar780/anYemu)): the GPL-3.0 fork this repository started from.
- **Wayondroid by yoro1836** ([yoro1836/wayondroid](https://github.com/yoro1836/wayondroid)): the original engine and architecture. The guest `init`, `zygote`, `system_server`, SurfaceFlinger and apps run as app processes on the userspace runtime, and the tree carries the `binderd`, `vine_wl`, `vine_pulse`, `vine_kumquat`, `vine_lmkd` and `vine_*` host/guest helpers.
- **tawcroot by Sophie Winter (TAWC)** ([yoro1836/tawc](https://github.com/yoro1836/tawc), MIT): the system-call and chroot runtime imported as `tawcroot/`. The MIT notice is kept in [tawcroot/LICENSE.MIT](tawcroot/LICENSE.MIT). **binderd** is the userspace binder driver in `tawcroot/`.
- **Waydroid** ([waydroid/waydroid](https://github.com/waydroid/waydroid)): the container-ready Android images, MAINLINE vendor image and Waydroid `hwcomposer`/init setup this builds on.
- **LineageOS** ([lineageos.org](https://lineageos.org/)): the LineageOS 20 GSI used for the one-tap image and test boxes.
- **Android Open Source Project (AOSP), Google** ([source.android.com](https://source.android.com/)): the Android platform and AOSP GSI source base.
- **gfxstream, Google/AOSP** ([google/gfxstream](https://github.com/google/gfxstream)): the graphics streaming stack for GPU acceleration.
- **Mesa, Mesa3D project** ([mesa3d.org](https://www.mesa3d.org/)): the guest Vulkan driver patches used with gfxstream.
- **rutabaga_gfx and kumquat, magma-gpu** ([magma-gpu/rutabaga_gfx](https://github.com/magma-gpu/rutabaga_gfx)): the GPU server library behind `vine_kumquat`.
- **QEMU (`qemu-arm`, user-mode), QEMU project** ([qemu.org](https://www.qemu.org/)): 32-bit app emulation in the root-engine bridge. QEMU is GPL-2.0-or-later.
- **Shizuku by RikkaApps** ([rikkaapps/Shizuku](https://github.com/RikkaApps/Shizuku)): optional non-root privileged helper used for root-engine support.
- **Kotlin, Kotlin Coroutines and Kotlin Serialization, JetBrains** ([JetBrains/kotlin](https://github.com/JetBrains/kotlin), [Kotlin/kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines), [Kotlin/kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization)): the app language and async/serialization libraries.
- **Jetpack Compose, Material 3, AndroidX Core/Lifecycle/Activity/Navigation/Room/DataStore, Google and Android Open Source Project** ([androidx/androidx](https://github.com/androidx/androidx)): the app UI and platform libraries.
- **Dagger/Hilt, Google** ([google/dagger](https://github.com/google/dagger)): dependency injection.
- **OkHttp, Square** ([square/okhttp](https://github.com/square/okhttp)): HTTP downloads.
- **Coil, coil-kt** ([coil-kt/coil](https://github.com/coil-kt/coil)): image loading.
- **Development and test tools:** JUnit, MockK, Truth, Espresso, kotlinx-coroutines-test and ktlint. **cleat by Sophie Winter** ([sphi/cleat](https://codeberg.org/sphi/cleat)) is used by the tawcroot host tests.
- **Earlier Android-in-a-container work:** Anbox and redroid informed the approach; they are not bundled in Zeal.

## License

Zeal is licensed under the GNU General Public License v3.0, see [LICENSE](LICENSE).

Wayondroid is licensed under the GNU General Public License v3.0, see
[LICENSE](LICENSE). tawcroot comes from TAWC (MIT).

The tawcroot MIT notice is kept in [tawcroot/LICENSE.MIT](tawcroot/LICENSE.MIT) (Copyright (c) 2026 Sophie Winter). Other third-party components keep their own licenses; the in-app **Licenses** screen lists the shipped libraries and their license texts.
