# GSI bridge overlay

A GSI box is a `.vrom` with a stock-style GSI `system.img` and a paired Waydroid
MAINLINE `vendor.img`. The Waydroid vendor half carries the host-facing HAL
modules (`/vendor/lib64/hw/hwcomposer.waydroid.so`,
`/vendor/lib64/hw/audio.primary.waydroid.so`, `/vendor/lib64/hw/gralloc.default.so`,
`vulkan.lvp.so`, `libpulse.so`, their init rc files), and the Zeal engine bundles
its own client-side shims in the APK. What a stock GSI system half does **not**
carry is the small set of Waydroid system files the engine expects. The GSI
bridge overlay supplies those at boot **without changing the GSI file**.

The overlay is copied into the extracted rootfs of the instance only, during
`prepare_rootfs` in `app/src/main/cpp/rootless/rootless_prep.cpp`
(`apply_gsi_bridge`). It is applied only when the instance was started as a GSI
box (`gsi_bridge=1`, sent by `VineVMManager.start` when the box manifest has
`"kind": "gsi"`). Each copied file is logged as `bridge: copied <path>` in
`<instance>/rootless/logs/prepare.log`, which the GSI diagnostic screen shows.

## Files carried in the overlay

Repo location: `strategies/gsi-bridge/arm64/` (packaged as
`assets/gsi-bridge/arm64`, extracted by `VineApplication.syncGsiBridgeAssets`
to `files/gsi-bridge/arm64`).

| File in overlay | Goes to rootfs | Where it comes from | Why the engine needs it |
| --- | --- | --- | --- |
| `system/etc/init/init.waydroid.rc` | `/system/etc/init/init.waydroid.rc` | Curated from Waydroid `lineage-20.0-20260927-VANILLA-waydroid_arm64_only-system.zip`, `system/etc/init/init.waydroid.rc` | Overrides the vendor audio HAL services and `vendor.hwcomposer-2-1` to run as user `host`, so they can open `/run/user/1000` and talk to `vine_pulse` (audio) and `vine_wl` (hwcomposer). Also creates `/data/waydroid_tmp` and starts `adbd` on `sys.boot_completed=1`. The multi-window `hidden_xml/pc.xml` bind and the `ro.vndk.version=28` bind from the original file were dropped: stock GSIs do not ship those files. |
| `system/etc/init/vendor.waydroid.task@1.0-service.rc` | `/system/etc/init/vendor.waydroid.task@1.0-service.rc` | Waydroid system image, `system/etc/init/vendor.waydroid.task@1.0-service.rc` | Defines the `task-hal-1-0` service (`vendor.waydroid.task@1.0::IWaydroidTask`) that Waydroid's framework polls during boot. The binary itself is supplied by the engine from the APK (`libwaydroid_task_service.so` -> `/vendor/bin/hw/vendor.waydroid.task@1.0-service`). |
| `vendor/waydroid.extra.prop` | appended to `/vendor/waydroid.prop` (and the waydroid block in `/vendor/build.prop` on OEM GSIs) | Zeal | Property fragment with `waydroid.multi_windows=false` and `persist.waydroid.multi_windows=false`, matching the dropped multi-window bind. The engine's own `waydroid_prop()` already writes the rest of the properties `vine_wl` and the guest read (`ro.hardware.gralloc`, `ro.hardware.egl`, `ro.hardware.vulkan`, `ro.sf.lcd_density`, `waydroid.background_start`, `waydroid.stub_sensors_hal`, ...). |

## Client libraries the engine already supplies (not in this folder)

These are built into the APK as native libraries and installed by
`rootless_prep.cpp` into the rootfs for every rootless instance, so they are not
duplicated in the overlay:

| Engine library (APK `lib/arm64/`) | Installed in the guest as | Why |
| --- | --- | --- |
| `libvine_gralloc.so` | `/vendor/lib64/hw/gralloc.default.so` (and `gralloc.vine.so` with GPU) | Vine gralloc shim: hands buffers between the guest and `vine_wl` / kumquat. |
| `libvine_mapper4.so` | `/vendor/lib64/hw/android.hardware.graphics.mapper@4.0-impl.so` | Mapper 4 shim for newer vendor images. |
| `libwaydroid_libhidlbase.so` | `/vendor/lib/libhidlbase.so` | Waydroid-patched libhidlbase (`isHostHalAllowed()`), matching the Waydroid hwcomposer. |
| `libwaydroid_task_service.so` | `/vendor/bin/hw/vendor.waydroid.task@1.0-service` | Task HAL binary, see above. |
| `libvine_vold_shim.so` | `/system/lib64/libvine_vold_shim.so` | FUSE/sdcard shim for vold. |
| `libvine_iptables.so` | `/system/bin/iptables` | Fake netfilter for netd. |
| `libvine_lmkd.so` | `/system/bin/vine_lmkd` | lmkd replacement. |
| `libvine_host_bridge.so` | `/system/bin/vine_host_bridge` | Guest side of the host hardware bridge. |
| `libvine_hal_service.so` | guest audio HAL passthrough service | Registers 64-bit audio HAL implementations. |
| `libvine_apex_service.so` | `/system/bin/vine_apex_service` | APEX package scan service. |
| `libvine_power_hal.so` | `/vendor/bin/hw/vendor.waydroid.power-service` | Power HAL AIDL service. |
| `libvine_vk_gfxstream.so` | `/vendor/lib64/hw/vulkan.gfxstream.so` | Vulkan ICD for GPU mode. |

## Fail-closed checks

When the bridge is enabled, `apply_gsi_bridge` fails the prepare stage (the log
then shows `Stage failed (prepare rootfs): GSI bridge: ...`) when:

- the overlay folder is missing or empty (the APK did not extract its assets);
- `vendor/waydroid.extra.prop` is missing;
- the paired vendor has no `/vendor/lib64/hw/hwcomposer.waydroid.so` (it is not
  the Waydroid MAINLINE vendor image, or pairing was bypassed).

## What is NOT bridged (honest limits)

- A stock AOSP/LineageOS GSI is **not** Waydroid's LineageOS system image. The
  Waydroid system image carries framework/system patches (for example its
  `init` import of `waydroid.prop`, SurfaceFlinger/HWC expectations, framework
  additions) that a few overlaid files cannot reproduce. The engine already
  patches some of this at prepare time (appending the waydroid properties to
  `/vendor/build.prop`, writing `/product/etc/init/vine-rootless.rc`, patching
  the hwcomposer binary when present), but no stock GSI boot has been verified
  on a phone yet.
- The overlay is **unproven on hardware**. It exists, is applied at start and
  is logged; a GSI box is expected to attempt boot and produce a readable
  failure log naming the stage (pairing, extract images, prepare rootfs,
  binderd, start init, boot, ...). Treat any first GSI boot as an experiment:
  send the GSI diagnostic screen log back.
