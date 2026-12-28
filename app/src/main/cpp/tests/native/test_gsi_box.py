#!/usr/bin/env python3
"""Host tests for rom/make_gsi_box.py and the GSI .vrom box format.

Runs on the host with python3 only: builds fake ext4 and sparse images, calls the
CLI, and inspects the resulting .vrom (a ZIP_STORED archive). Also checks that
rom/package_vrom.py --kind waydroid still packs Waydroid boxes.
"""

import hashlib
import json
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib
from pathlib import Path

BLOCK = 4096
SPARSE_MAGIC = 0xED26FF3A
EROFS_MAGIC = 0xE0F5E1E2
EXT4_MAGIC = 0xEF53


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def ext4(blocks: int = 8, seed: int = 1) -> bytes:
    data = bytearray(((i * 31 + seed) & 0xFF) for i in range(blocks * BLOCK))
    struct.pack_into("<H", data, 1080, EXT4_MAGIC)
    struct.pack_into("<I", data, 1028, blocks)
    struct.pack_into("<i", data, 1048, 2)  # 4096 byte blocks
    return bytes(data)


def erofs() -> bytes:
    data = bytearray(2 * BLOCK)
    struct.pack_into("<I", data, 1024, EROFS_MAGIC)
    return bytes(data)


def sparse(total_blocks: int, chunks) -> bytes:
    header = struct.pack("<IHHHHIIII", SPARSE_MAGIC, 1, 0, 28, 12, BLOCK, total_blocks, len(chunks), 0)
    body = b"".join(struct.pack("<HHII", kind, 0, blocks, 12 + len(payload)) + payload for kind, blocks, payload in chunks)
    return header + body


class Runner:
    def __init__(self, repo: Path):
        self.repo = repo
        self.cli = repo / "rom" / "make_gsi_box.py"
        self.package_vrom = repo / "rom" / "package_vrom.py"
        self.count = 0

    def run(self, args, cwd: Path):
        return subprocess.run(
            [sys.executable, str(self.cli), *args],
            cwd=str(cwd),
            capture_output=True,
            text=True,
        )

    def make_images(self, root: Path, system: bytes = None, vendor: bytes = None) -> Path:
        images = root / "images"
        images.mkdir(parents=True, exist_ok=True)
        if system is not None:
            (images / "system.img").write_bytes(system)
        if vendor is not None:
            (images / "vendor.img").write_bytes(vendor)
        return images

    def check(self, name: str, condition: bool, detail: str = ""):
        self.count += 1
        if not condition:
            raise AssertionError(f"FAIL: {name} {detail}")
        print(f"ok {self.count} - {name}")

    def expect_error(self, name: str, args, cwd: Path, fragment: str, out: Path):
        result = self.run(args, cwd)
        self.check(name + " (exit code)", result.returncode != 0, f"got {result.returncode}: {result.stdout}")
        self.check(name + " (message)", fragment.lower() in result.stderr.lower(), f"stderr was: {result.stderr.strip()}")
        self.check(name + " (no output)", not out.exists())
        self.check(name + " (no part file)", not out.with_name(out.name + ".part").exists())


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: test_gsi_box.py REPO_ROOT", file=sys.stderr)
        return 2
    runner = Runner(Path(sys.argv[1]).resolve())
    manifest_obj = {
        "name": "AOSP GSI 13",
        "androidVersion": "13",
        "apiLevel": 33,
        "abis": ["arm64-v8a"],
        "description": "Plain AOSP image",
    }

    with tempfile.TemporaryDirectory(prefix="zeal-gsi-box-test-") as tmp_text:
        tmp = Path(tmp_text)
        out = tmp / "gsi.vrom"
        system = ext4(8, 1)
        vendor = ext4(4, 2)
        images = runner.make_images(tmp, system, vendor)

        # 1. Valid box from CLI flags
        result = runner.run(
            [
                str(images),
                str(out),
                "--name",
                "AOSP GSI 13",
                "--android-version",
                "13",
                "--api-level",
                "33",
                "--abi",
                "arm64-v8a",
                "--description",
                "Plain AOSP image",
            ],
            tmp,
        )
        runner.check("builds a box from flags", result.returncode == 0, result.stderr.strip())
        runner.check("box exists", out.is_file())
        with zipfile.ZipFile(out) as zf:
            infos = zf.infolist()
            runner.check(
                "entries are manifest, system, vendor in order",
                [i.filename for i in infos] == ["manifest.json", "system.img", "vendor.img"],
                str([i.filename for i in infos]),
            )
            runner.check("every entry is stored, not deflated", all(i.compress_type == zipfile.ZIP_STORED for i in infos))
            runner.check(
                "stored sizes and CRCs match the images",
                infos[1].file_size == len(system)
                and infos[2].file_size == len(vendor)
                and infos[1].CRC == (zlib.crc32(system) & 0xFFFFFFFF)
                and infos[2].CRC == (zlib.crc32(vendor) & 0xFFFFFFFF),
            )
            manifest = json.loads(zf.read("manifest.json"))
            runner.check("kind is gsi", manifest["kind"] == "gsi")
            runner.check("displayName", manifest["displayName"] == "AOSP GSI 13")
            runner.check("androidVersion", manifest["androidVersion"] == "13")
            runner.check("apiLevel", manifest["apiLevel"] == 33)
            runner.check("description", manifest["description"] == "Plain AOSP image")
            runner.check("supportedAbis", manifest["supportedAbis"] == ["arm64-v8a"])
            runner.check("has32BitSupport is false", manifest["has32BitSupport"] is False)
            runner.check(
                "sha256 of every image is stored",
                manifest["sha256"] == {"system.img": sha256(system), "vendor.img": sha256(vendor)},
            )
            runner.check(
                "sizes of every image are stored",
                manifest["sizes"] == {"system.img": len(system), "vendor.img": len(vendor)},
            )
            runner.check("systemFormat is ext4", manifest["systemFormat"] == "ext4")
            runner.check("system bytes are unchanged", zf.read("system.img") == system)
            runner.check("vendor bytes are unchanged", zf.read("vendor.img") == vendor)

        # 2. Default gsi-manifest.json in the images folder, no vendor
        images2 = runner.make_images(tmp / "case2", ext4(6, 3))
        (images2 / "gsi-manifest.json").write_text(json.dumps(manifest_obj))
        out2 = tmp / "case2.vrom"
        result = runner.run([str(images2), str(out2)], tmp)
        runner.check("builds from the default gsi-manifest.json", result.returncode == 0, result.stderr.strip())
        with zipfile.ZipFile(out2) as zf:
            runner.check("no vendor entry without vendor.img", zf.namelist() == ["manifest.json", "system.img"])
            manifest2 = json.loads(zf.read("manifest.json"))
            runner.check("vendor is absent from sha256", list(manifest2["sha256"]) == ["system.img"])

        # 3. Explicit --manifest file
        manifest_file = tmp / "custom-manifest.json"
        manifest_file.write_text(json.dumps({**manifest_obj, "name": "From file", "abis": ["arm64-v8a", "armeabi-v7a"]}))
        images3 = runner.make_images(tmp / "case3", ext4())
        out3 = tmp / "case3.vrom"
        result = runner.run([str(images3), str(out3), "--manifest", str(manifest_file)], tmp)
        runner.check("builds from --manifest", result.returncode == 0, result.stderr.strip())
        with zipfile.ZipFile(out3) as zf:
            manifest3 = json.loads(zf.read("manifest.json"))
            runner.check("manifest file name is used", manifest3["displayName"] == "From file")
            runner.check("32-bit ABI sets has32BitSupport", manifest3["has32BitSupport"] is True)

        # 4. Sparse image is expanded
        raw_sparse = ext4(3, 5)
        sparse_image = sparse(
            7,
            [
                (0xCAC1, 3, raw_sparse),
                (0xCAC2, 1, bytes([1, 2, 3, 4])),
                (0xCAC3, 1, b""),
                (0xCAC4, 0, b"\0\0\0\0"),
                (0xCAC2, 1, b"\0\0\0\0"),
                (0xCAC3, 1, b""),
            ],
        )
        images4 = runner.make_images(tmp / "case4", sparse_image)
        out4 = tmp / "case4.vrom"
        result = runner.run([str(images4), str(out4), "--manifest", str(manifest_file)], tmp)
        runner.check("builds from a sparse image", result.returncode == 0, result.stderr.strip())
        expected = raw_sparse + bytes([1, 2, 3, 4]) * (BLOCK // 4) + bytes(3 * BLOCK)
        with zipfile.ZipFile(out4) as zf:
            manifest4 = json.loads(zf.read("manifest.json"))
            runner.check("sparse image is expanded", zf.read("system.img") == expected)
            runner.check("sparse hash is for the expanded image", manifest4["sha256"]["system.img"] == sha256(expected))
            runner.check("sparse size is the expanded size", manifest4["sizes"]["system.img"] == len(expected))

        # 5. Manifest and flag errors (never a crash, no output)
        def bad_manifest(label: str, obj, fragment: str):
            path = tmp / f"bad-{label}.json"
            path.write_text(json.dumps(obj))
            expect_err = tmp / f"bad-{label}.vrom"
            runner.expect_error(
                f"rejects manifest: {label}",
                [str(images), str(expect_err), "--manifest", str(path)],
                tmp,
                fragment,
                expect_err,
            )

        bad_manifest("missing-name", {k: v for k, v in manifest_obj.items() if k != "name"}, "missing the field 'name'")
        bad_manifest("unknown-field", {**manifest_obj, "vendor": "x"}, "unknown field 'vendor'")
        bad_manifest("api-string", {**manifest_obj, "apiLevel": "33"}, "whole number")
        bad_manifest("api-float", {**manifest_obj, "apiLevel": 33.5}, "whole number")
        bad_manifest("api-bool", {**manifest_obj, "apiLevel": True}, "whole number")
        bad_manifest("api-low", {**manifest_obj, "apiLevel": 20}, "between 21 and 100")
        bad_manifest("api-high", {**manifest_obj, "apiLevel": 101}, "between 21 and 100")
        bad_manifest("version", {**manifest_obj, "androidVersion": "banana"}, "version number like 13")
        bad_manifest("blank-name", {**manifest_obj, "name": "   "}, "must not be empty")
        bad_manifest("long-name", {**manifest_obj, "name": "x" * 81}, "at most 80 characters")
        bad_manifest("newline-name", {**manifest_obj, "name": "two\nlines"}, "one line")
        bad_manifest("long-description", {**manifest_obj, "description": "x" * 501}, "at most 500 characters")
        bad_manifest("unknown-abi", {**manifest_obj, "abis": ["arm64-v8a", "mips"]}, "unknown ABI 'mips'")
        bad_manifest("duplicate-abi", {**manifest_obj, "abis": ["arm64-v8a", "arm64-v8a"]}, "more than once")
        bad_manifest("32bit-only", {**manifest_obj, "abis": ["armeabi-v7a"]}, "must include arm64-v8a")
        bad_manifest("empty-abis", {**manifest_obj, "abis": []}, "at least one ABI")

        bad_json = tmp / "bad-json.json"
        bad_json.write_text("{not json")
        out_bad = tmp / "bad-json.vrom"
        runner.expect_error("rejects invalid JSON", [str(images), str(out_bad), "--manifest", str(bad_json)], tmp, "not valid JSON", out_bad)

        runner.expect_error(
            "rejects mixing --manifest and flags",
            [str(images), str(tmp / "mix.vrom"), "--manifest", str(manifest_file), "--name", "x"],
            tmp,
            "not both",
            tmp / "mix.vrom",
        )
        runner.expect_error(
            "names missing flags",
            [str(images), str(tmp / "missing.vrom"), "--name", "x"],
            tmp,
            "Missing manifest fields",
            tmp / "missing.vrom",
        )
        runner.expect_error(
            "names a missing manifest file",
            [str(images), str(tmp / "nofile.vrom"), "--manifest", str(tmp / "nope.json")],
            tmp,
            "Could not read the manifest",
            tmp / "nofile.vrom",
        )

        # 6. Image errors
        def image_error(label: str, system_bytes, vendor_bytes, fragment: str, flags=None):
            case = tmp / f"img-{label}"
            imgs = runner.make_images(case, system_bytes, vendor_bytes)
            target = tmp / f"img-{label}.vrom"
            args = [str(imgs), str(target)] + (flags or ["--manifest", str(manifest_file)])
            runner.expect_error(f"rejects image: {label}", args, tmp, fragment, target)

        image_error("empty", b"", None, "empty")
        image_error("foreign", b"PK\x03\x04super.img", None, "not an ext4, EROFS or Android sparse image")
        image_error("erofs", erofs(), None, "EROFS")
        image_error("cut-ext4", ext4(8)[: 6 * BLOCK], None, "cut short")
        image_error("cut-vendor", ext4(8), ext4(8)[: 4 * BLOCK], "vendor.img is cut short")
        cut_sparse = sparse(2, [(0xCAC1, 2, ext4(2))])[:6000]
        image_error("cut-sparse", cut_sparse, None, "cut short")
        short_sparse = sparse(5, [(0xCAC1, 2, ext4(2))])
        image_error("sparse-blocks", short_sparse, None, "cut short")
        missing = tmp / "img-missing"
        missing.mkdir(parents=True, exist_ok=True)
        runner.expect_error(
            "rejects missing system.img",
            [str(missing), str(tmp / "missing-system.vrom"), "--manifest", str(manifest_file)],
            tmp,
            "system.img is missing",
            tmp / "missing-system.vrom",
        )

        # 7. Existing Waydroid packaging still works
        wd = runner.make_images(tmp / "waydroid", ext4(8, 7), ext4(4, 8))
        wd_out = tmp / "waydroid.vrom"
        result = subprocess.run(
            [
                sys.executable,
                str(runner.package_vrom),
                "--kind",
                "waydroid",
                "--name",
                "Waydroid LineageOS 20",
                "--android-version",
                "13",
                "--api-level",
                "33",
                str(wd),
                str(wd_out),
            ],
            cwd=str(tmp),
            capture_output=True,
            text=True,
        )
        runner.check("package_vrom --kind waydroid still builds", result.returncode == 0, result.stderr.strip())
        with zipfile.ZipFile(wd_out) as zf:
            manifest_wd = json.loads(zf.read("manifest.json"))
            runner.check("waydroid manifest keeps kind waydroid", manifest_wd["kind"] == "waydroid")
            runner.check(
                "waydroid manifest keeps sha256 of both images",
                set(manifest_wd["sha256"]) == {"system.img", "vendor.img"},
            )

    print(f"PASS: {runner.count} checks")
    return 0


if __name__ == "__main__":
    sys.exit(main())
