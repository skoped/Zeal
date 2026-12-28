# GSI box import (`.vrom` made from raw GSI images)

A GSI box is the normal Zeal `.vrom` container: a ZIP (stored, not compressed) with
`manifest.json`, `system.img` and an optional `vendor.img`. The importer builds one
from a plain GSI `system.img` + optional `vendor.img` + a small manifest.

## What the user supplies

1. **`system.img`** — a raw GSI system image (AOSP GSI, LineageOS GSI, Phh-Treble, …).
   It must be a system-as-root ext4 image, or an Android sparse image whose expanded
   content is ext4.
2. **`vendor.img`** (optional) — another ext4 (or sparse-ext4) image. In Phase 2 this is
   just stored in the box as given. Pairing a GSI with a vendor image is Phase 3.
3. **A manifest** — either a `gsi-manifest.json` file or the four fields typed in the
   app's **ROMs → GSI box** dialog:

```json
{
  "name": "AOSP GSI 13",
  "androidVersion": "13",
  "apiLevel": 33,
  "abis": ["arm64-v8a"],
  "description": "Plain AOSP image"
}
```

| Field | Required | Rule |
| --- | --- | --- |
| `name` | yes | one line, 1–80 characters |
| `androidVersion` | yes | 1–3 dot parts, each 1–99 (for example `13`, `14.0`) |
| `apiLevel` | yes | whole number, 21–100 |
| `abis` | yes | list of known ABIs, no duplicates, must include `arm64-v8a` |
| `description` | no | text, at most 500 characters |

Known ABIs: `arm64-v8a`, `armeabi-v7a`, `armeabi`, `x86_64`, `x86`.
Unknown manifest fields are refused, so a typo like `"api_level"` does not pass silently.

## What the importer writes

`manifest.json` in the box:

```json
{
  "kind": "gsi",
  "displayName": "AOSP GSI 13",
  "androidVersion": "13",
  "apiLevel": 33,
  "description": "Plain AOSP image",
  "supportedAbis": ["arm64-v8a"],
  "has32BitSupport": false,
  "releaseDate": "",
  "sha256": { "system.img": "…", "vendor.img": "…" },
  "sizes": { "system.img": 123, "vendor.img": 456 },
  "systemFormat": "ext4"
}
```

The SHA-256 and size are of the **stored** bytes. Sparse images are expanded before
storing, so the hash always matches the raw ext4 image that the app will read.
The existing `.vrom` importer (`InstanceProvisioner`) verifies these hashes when it
unpacks an instance.

## What the importer rejects

| Input | Error |
| --- | --- |
| JSON that does not parse, or is not an object | `The manifest is not valid JSON…` / `must be a JSON object…` |
| missing field, wrong type, unknown field | message names the field |
| empty/too-long `name`, bad `androidVersion`, `apiLevel` outside 21–100 | message names the rule |
| empty/unknown/duplicate ABIs, or no `arm64-v8a` | message names the ABI problem |
| empty file, zip, `super.img` or any non-image | `not an ext4, EROFS or Android sparse image (a super.img has to be unpacked first)` |
| EROFS image (also inside sparse) | `EROFS image. The current engine can only start ext4 images.` |
| sparse image with a bad header/chunk/block count | `damaged or unknown sparse image header` / `damaged sparse chunk` |
| file shorter than the size the provider announced | `is cut short: it should have N bytes but M bytes were read` |
| ext4 file shorter than its superblock declares | `is cut short: its ext4 filesystem declares N blocks…` |
| not enough free storage | `Not enough free storage. Packing this GSI box needs about …` |
| cancelled import | the partial `.part` file and staged images are deleted |

## Command line tool (no phone needed)

`rom/make_gsi_box.py` builds the same box on a computer:

```sh
python3 rom/make_gsi_box.py images/ my-gsi.vrom --manifest gsi-manifest.json
# or, if images/ holds system.img, optional vendor.img and gsi-manifest.json:
python3 rom/make_gsi_box.py images/ my-gsi.vrom
# or pass the fields directly:
python3 rom/make_gsi_box.py images/ my-gsi.vrom \
    --name "AOSP GSI 13" --android-version 13 --api-level 33 --abi arm64-v8a
```

Host tests: `sh app/src/main/cpp/tests/native/run_gsi_box_tests.sh`
(runs `rom/make_gsi_box.py` and checks the box format, error cases, and that
`rom/package_vrom.py --kind waydroid` still packs Waydroid boxes).

## Vendor pairing (Phase 3)

When a vendor image is picked in **ROMs → GSI box** (a `vendor.img` or a Waydroid
vendor `.zip` that contains `vendor.img`), the app reads the properties from both
images before it packs anything and enforces the pairing rules
(`GsiPairing.kt`, unit tested in `GsiPairingTest.kt` and `GsiBoxImporterTest.kt`):

- arm64 only: `arm64-v8a` is the only ABI in the manifest and in both images
  (no 32-bit ABI listed);
- the vendor must be Waydroid's MAINLINE-style vendor (`brand`/manufacturer
  `waydroid`, `ro.board.platform=waydroid`, `ro.vndk.version` equal to its SDK);
- the GSI's `ro.build.version.sdk` must equal the vendor's
  `ro.vendor.build.version.sdk`, or be one level newer with the same major digit
  (for example vendor 33, GSI 34), and must match the manifest `apiLevel`.

A refused pair leaves no `.vrom` and no `.part` file. A passing pair stores a
`pairing` object in `manifest.json` (rule, both API levels, ABIs, fingerprints,
brand, vndk). At start, a GSI box without `vendor.img` or without that pairing
record is refused with a `Stage: pairing` message before the engine runs.

The overlay a GSI box needs on the system side and the engine's fail-closed
checks are described in [gsi-bridge.md](gsi-bridge.md). `rom/make_gsi_box.py`
still packs boxes without a pairing record; the app refuses to start such a box
until it is packed again in the app with the vendor image. No stock GSI boot has
been verified on a phone yet.
