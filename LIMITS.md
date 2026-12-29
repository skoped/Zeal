# What Zeal cannot do yet

Zeal runs Android guests on a stock phone without root. That has limits. This
page lists them so you find them before you hit them. The in-app **Limits**
page (Settings → Limits) shows the same facts and works offline.

Zeal is experimental. No GSI boot has been verified on a real phone yet.

## Networking

Android's network daemon (`netd`) does not work as-is without root. A guest may
have no network, or only partly working network.

What you see: apps in the guest cannot reach the internet, or some apps fail
when they try to use the network.

A ROM-side patch may be needed for reliable guest networking. Zeal already
starts the guest with its own network helpers, but that does not make every
ROM work.

## FUSE and shared storage

There is no FUSE in the guest without root. FUSE is how normal Android shares
storage between apps and the phone.

What does not work: the guest cannot see host folders the way a normal Android
device does. Shared storage between the phone and the guest is limited.

## 32-bit apps

The guest is arm64 only.

What does not work: 32-bit-only apps cannot install or run. An app must have an
arm64 build to work in the guest.

## Snapshots and app icons

Snapshots are not supported yet. Every start is a cold boot.

App icons are not supported yet. Icons may be blank in the launcher and in
app lists.

## Phantom process killer

Android may kill the guest's child processes to save memory or battery. This
can stop the guest without a clear error.

You can turn this monitor off from a computer with USB debugging:

```
adb shell settings put global settings_enable_monitor_phantom_procs false
```

This needs a computer and a USB cable. The command changes a system setting on
the phone. It does not need root, but it does need adb access.

## GPU

GPU acceleration is experimental. It needs a Vulkan driver that can draw the
whole display. CPU rendering is not available as a fallback.

What you see when it fails: a black or frozen display, or the GPU host process
dies and the guest stops.

## Kernel page size

A guest with 4 KB pages does not work on a phone with a 16 KB page kernel.

The OnePlus 15 this app is written for has a 4 KB kernel, so this limit does
not apply to that phone. The general rule is: the guest page size must match
the phone kernel's page size.

## Vendor pairing

A GSI box needs a matching Waydroid MAINLINE vendor image, not an OEM vendor
image. The rules are:

- arm64 only, on both the GSI system image and the vendor image;
- the vendor must be a Waydroid MAINLINE-style vendor;
- the API levels must be equal, or the GSI may be one level newer with the
  same major version.

Zeal checks these rules before packing the box and before any boot attempt. A
failed check names the rule or the property that failed. See
[docs/gsi-bridge.md](docs/gsi-bridge.md) for what the system-side bridge
overlay adds and what it does not bridge.

## One guest at a time

The engine runs one guest at a time. A second start is queued and waits until
the first guest stops. Zeal tells you this in one sentence and does not pretend
both are running. See [docs/instance-concurrency.md](docs/instance-concurrency.md).

## Untested ground

No GSI boot has been verified on a real phone yet. A stock GSI may fail to boot
or stop at any stage. Zeal tries to log the failed stage so you can report it.
Treat any GSI boot as an experiment.
