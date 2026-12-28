#!/usr/bin/env python3
"""Build a GSI .vrom box from a folder of raw images and a manifest.

The box is a ZIP_STORED archive holding manifest.json, system.img and an optional
vendor.img, the same container format the app imports for Waydroid images. The
manifest stores the SHA-256 and size of every image.

Usage:
  python3 rom/make_gsi_box.py IMAGES_DIR OUT.vrom --manifest gsi-manifest.json
  python3 rom/make_gsi_box.py IMAGES_DIR OUT.vrom --name "AOSP 13" \\
      --android-version 13 --api-level 33 --abi arm64-v8a
"""

import argparse
import hashlib
import json
import re
import shutil
import struct
import sys
import tempfile
import zipfile
import zlib
from pathlib import Path

KIND = "gsi"
KNOWN_ABIS = ["arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86"]
ALLOWED_FIELDS = ("name", "androidVersion", "apiLevel", "abis", "description")
REQUIRED_FIELDS = ("name", "androidVersion", "apiLevel", "abis")
MAX_NAME = 80
MAX_DESCRIPTION = 500
MIN_API, MAX_API = 21, 100
MIN_VERSION, MAX_VERSION = 1, 99
MAX_VERSION_PARTS = 3
VERSION_PART = re.compile(r"^[0-9]{1,2}$")

BUFFER = 256 * 1024
MB = 1024 * 1024
SAFETY_BYTES = 16 * MB
SPARSE_MAGIC = 0xED26FF3A
EROFS_MAGIC = 0xE0F5E1E2
EXT4_MAGIC = 0xEF53
CHUNK_RAW, CHUNK_FILL, CHUNK_SKIP, CHUNK_CRC = 0xCAC1, 0xCAC2, 0xCAC3, 0xCAC4


class BoxError(Exception):
    """A user facing error: a bad manifest or a bad image."""


# ---------------------------------------------------------------- manifest --


def validate_manifest(manifest) -> dict:
    if not isinstance(manifest, dict):
        raise BoxError("The manifest must be a JSON object with the fields: " + ", ".join(REQUIRED_FIELDS) + ".")
    for key in manifest:
        if key not in ALLOWED_FIELDS:
            raise BoxError(
                f"The manifest has an unknown field '{key}'. Allowed fields: " + ", ".join(ALLOWED_FIELDS) + "."
            )
    for field in REQUIRED_FIELDS:
        if field not in manifest:
            raise BoxError(f"The manifest is missing the field '{field}'.")

    name = manifest["name"]
    if not isinstance(name, str):
        raise BoxError("The manifest field 'name' must be text.")
    name = name.strip()
    if not name:
        raise BoxError("The manifest field 'name' must not be empty.")
    if len(name) > MAX_NAME:
        raise BoxError(f"The manifest field 'name' must be at most {MAX_NAME} characters.")
    if any(ord(c) < 32 or ord(c) == 127 for c in name):
        raise BoxError("The manifest field 'name' must be one line of plain text.")

    version = manifest["androidVersion"]
    if not isinstance(version, str):
        raise BoxError("The manifest field 'androidVersion' must be text.")
    version = version.strip()
    parts = version.split(".")
    valid_version = (
        1 <= len(parts) <= MAX_VERSION_PARTS
        and all(VERSION_PART.match(p) and MIN_VERSION <= int(p) <= MAX_VERSION for p in parts)
    )
    if not valid_version:
        raise BoxError(f"The manifest field 'androidVersion' must be a version number like 13 or 14.0 (got '{version}').")

    api = manifest["apiLevel"]
    if type(api) is not int:
        raise BoxError("The manifest field 'apiLevel' must be a whole number, for example 33.")
    if not (MIN_API <= api <= MAX_API):
        raise BoxError(f"The manifest field 'apiLevel' must be between {MIN_API} and {MAX_API} (got {api}).")

    abis = manifest["abis"]
    if not isinstance(abis, list):
        raise BoxError("The manifest field 'abis' must be a list of ABI names, for example [\"arm64-v8a\"].")
    if not abis:
        raise BoxError("The manifest field 'abis' must list at least one ABI.")
    cleaned_abis = []
    for index, abi in enumerate(abis):
        if not isinstance(abi, str):
            raise BoxError(f"The manifest field 'abis' entry {index} must be a string, for example \"arm64-v8a\".")
        cleaned_abis.append(abi.strip())
    unknown = next((a for a in cleaned_abis if a not in KNOWN_ABIS), None)
    if unknown is not None:
        raise BoxError(
            f"The manifest field 'abis' has an unknown ABI '{unknown}'. Known ABIs: " + ", ".join(KNOWN_ABIS) + "."
        )
    duplicate = next((a for a in cleaned_abis if cleaned_abis.count(a) > 1), None)
    if duplicate is not None:
        raise BoxError(f"The manifest field 'abis' lists '{duplicate}' more than once.")
    if "arm64-v8a" not in cleaned_abis:
        raise BoxError("The manifest field 'abis' must include arm64-v8a. Zeal only runs 64-bit guest images.")

    description = manifest.get("description", "")
    if not isinstance(description, str):
        raise BoxError("The manifest field 'description' must be text.")
    description = description.strip()
    if len(description) > MAX_DESCRIPTION:
        raise BoxError(f"The manifest field 'description' must be at most {MAX_DESCRIPTION} characters.")

    return {
        "name": name,
        "androidVersion": version,
        "apiLevel": api,
        "abis": cleaned_abis,
        "description": description,
    }


def parse_manifest_text(text: str) -> dict:
    try:
        root = json.loads(text)
    except json.JSONDecodeError as exc:
        raise BoxError(f"The manifest is not valid JSON: {exc.msg} (line {exc.lineno}, column {exc.colno}).") from None
    return validate_manifest(root)


# ------------------------------------------------------------------ images --


def detect_format(head: bytes, name: str) -> str:
    if not head:
        raise BoxError(f"{name} is empty")
    if len(head) >= 4 and struct.unpack_from("<I", head, 0)[0] == SPARSE_MAGIC:
        return "sparse"
    if len(head) >= 1028 and struct.unpack_from("<I", head, 1024)[0] == EROFS_MAGIC:
        return "erofs"
    if len(head) >= 1082 and struct.unpack_from("<H", head, 1080)[0] == EXT4_MAGIC:
        return "ext4"
    raise BoxError(f"{name} is not an ext4, EROFS or Android sparse image (a super.img has to be unpacked first)")


def check_ext4_length(path: Path, name: str, size: int) -> None:
    with path.open("rb") as f:
        sb = f.read(1082)
    if len(sb) < 1082:
        raise BoxError(f"{name} is cut short: the image has only {len(sb)} bytes.")
    if struct.unpack_from("<H", sb, 1080)[0] != EXT4_MAGIC:
        raise BoxError(f"{name} does not contain an ext4 filesystem")
    blocks = struct.unpack_from("<I", sb, 1028)[0]
    log_block = struct.unpack_from("<i", sb, 1048)[0]
    if not 0 <= log_block <= 6:
        raise BoxError(f"{name} has an invalid ext4 superblock (block size code {log_block})")
    block_size = 1024 << log_block
    declared = blocks * block_size
    if declared > 0 and size < declared:
        raise BoxError(
            f"{name} is cut short: its ext4 filesystem declares {blocks} blocks of {block_size} bytes "
            f"({declared} bytes), but the image has only {size} bytes."
        )


def hash_and_crc(path: Path) -> tuple:
    digest = hashlib.sha256()
    crc = 0
    size = 0
    with path.open("rb") as f:
        while True:
            chunk = f.read(BUFFER)
            if not chunk:
                break
            digest.update(chunk)
            crc = zlib.crc32(chunk, crc)
            size += len(chunk)
    return digest.hexdigest(), crc & 0xFFFFFFFF, size


def expand_sparse(src: Path, name: str, dst: Path) -> None:
    total_blocks = 0
    block_size = 0
    with src.open("rb") as f:
        header = f.read(28)
        if len(header) < 28:
            raise BoxError(f"{name} is cut short: the sparse image header is incomplete.")
        (
            _magic,
            major,
            _minor,
            header_size,
            chunk_header_size,
            block_size,
            total_blocks,
            total_chunks,
            _checksum,
        ) = struct.unpack("<IHHHHIIII", header)
        if major != 1 or header_size < 28 or chunk_header_size < 12:
            raise BoxError(f"{name} has a damaged or unknown sparse image header")
        if not (4 <= block_size <= 16 * MB and block_size % 4 == 0 and total_blocks > 0):
            raise BoxError(f"{name} has a damaged or unknown sparse image header")
        remaining = header_size - 28
        if remaining:
            f.read(remaining)
        block = bytearray(0)
        written_blocks = 0
        with dst.open("wb") as out:
            for index in range(total_chunks):
                chunk_header = f.read(chunk_header_size)
                if len(chunk_header) < 12:
                    raise BoxError(f"{name} is cut short (sparse chunk {index} of {total_chunks}).")
                chunk_type, _reserved, chunk_blocks, total_size = struct.unpack_from("<HHII", chunk_header, 0)
                chunk_bytes = chunk_blocks * block_size
                if chunk_type == CHUNK_RAW:
                    expected = chunk_bytes
                elif chunk_type in (CHUNK_FILL, CHUNK_CRC):
                    expected = 4
                elif chunk_type == CHUNK_SKIP:
                    expected = 0
                else:
                    raise BoxError(f"{name} has an unknown sparse chunk type {chunk_type:#x}.")
                if total_size != chunk_header_size + expected:
                    raise BoxError(f"{name} has a damaged sparse chunk {index}.")
                if chunk_type != CHUNK_CRC:
                    written_blocks += chunk_blocks
                    if written_blocks > total_blocks:
                        raise BoxError(f"{name} has more sparse blocks than its header declares.")
                if chunk_type == CHUNK_RAW:
                    left = chunk_bytes
                    while left > 0:
                        data = f.read(min(left, BUFFER))
                        if not data:
                            raise BoxError(f"{name} is cut short (sparse chunk {index} of {total_chunks}).")
                        out.write(data)
                        left -= len(data)
                elif chunk_type == CHUNK_FILL:
                    pattern = f.read(4)
                    if len(pattern) < 4:
                        raise BoxError(f"{name} is cut short (sparse chunk {index} of {total_chunks}).")
                    if pattern != b"\x00\x00\x00\x00":
                        block = bytearray((pattern * (BUFFER // 4))[:BUFFER])
                        left = chunk_bytes
                        while left > 0:
                            n = min(left, BUFFER)
                            out.write(memoryview(block)[:n])
                            left -= n
                    else:
                        left = chunk_bytes
                        while left > 0:
                            n = min(left, BUFFER)
                            out.write(bytes(n))
                            left -= n
                elif chunk_type == CHUNK_SKIP:
                    left = chunk_bytes
                    zero = bytes(min(left, BUFFER))
                    while left > 0:
                        n = min(left, len(zero))
                        out.write(zero[:n])
                        left -= n
                elif chunk_type == CHUNK_CRC:
                    if len(f.read(4)) < 4:
                        raise BoxError(f"{name} is cut short (sparse chunk {index} of {total_chunks}).")
        if written_blocks != total_blocks:
            raise BoxError(
                f"{name} is cut short: its sparse header declares {total_blocks} blocks but the image has {written_blocks}."
            )


def stage_image(path: Path, name: str, tempdir: Path) -> dict:
    """Validates one image, expands sparse images into tempdir, and returns its metadata."""
    size = path.stat().st_size
    with path.open("rb") as f:
        head = f.read(4096)
    fmt = detect_format(head, name)
    if fmt == "erofs":
        raise BoxError(
            f"{name} is an EROFS image. The current engine can only start ext4 images. "
            "Convert it to an ext4 GSI image and try again."
        )
    staged = path
    staged_format = fmt
    if fmt == "sparse":
        staged = tempdir / f"{name}.expanded"
        expand_sparse(path, name, staged)
        with staged.open("rb") as f:
            expanded_head = f.read(4096)
        staged_format = detect_format(expanded_head, name)
        if staged_format == "erofs":
            raise BoxError(
                f"{name} is an EROFS image inside a sparse wrapper. The current engine can only start ext4 images. "
                "Convert it to an ext4 GSI image and try again."
            )
        if staged_format != "ext4":
            raise BoxError(f"{name} does not contain an ext4 filesystem")
        check_ext4_length(staged, name, staged.stat().st_size)
    else:
        check_ext4_length(path, name, size)
    sha, crc, real_size = hash_and_crc(staged)
    return {"staged": staged, "format": staged_format, "sha256": sha, "crc32": crc, "size": real_size}


# --------------------------------------------------------------------- box --


def build_box(images_dir: Path, output: Path, manifest_input: dict) -> dict:
    manifest = validate_manifest(manifest_input)
    system_path = images_dir / "system.img"
    if not system_path.is_file():
        raise BoxError(f"system.img is missing from {images_dir}")
    vendor_path = images_dir / "vendor.img"
    vendor_path = vendor_path if vendor_path.is_file() else None

    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix=".gsi-box-", dir=str(output.parent)) as tmp:
        tempdir = Path(tmp)
        try:
            system = stage_image(system_path, "system.img", tempdir)
            vendor = stage_image(vendor_path, "vendor.img", tempdir) if vendor_path else None
        except BoxError:
            raise
        needed = system["size"] + (vendor["size"] if vendor else 0)
        free = shutil.disk_usage(output.parent).free
        required = needed * 2 + SAFETY_BYTES
        if free < required:
            raise BoxError(
                f"Not enough free storage. Packing this GSI box needs about {required // MB} MB "
                f"and only {free // MB} MB are free."
            )

        description = manifest["description"] or (
            "GSI box packed by Zeal from system.img" + (" and vendor.img" if vendor else "") + "."
        )
        hashes = {"system.img": system["sha256"]}
        sizes = {"system.img": system["size"]}
        if vendor:
            hashes["vendor.img"] = vendor["sha256"]
            sizes["vendor.img"] = vendor["size"]
        box = {
            "kind": KIND,
            "displayName": manifest["name"],
            "androidVersion": manifest["androidVersion"],
            "apiLevel": manifest["apiLevel"],
            "description": description,
            "supportedAbis": manifest["abis"],
            "has32BitSupport": any(a.startswith("armeabi") for a in manifest["abis"]),
            "releaseDate": "",
            "sha256": hashes,
            "sizes": sizes,
            "systemFormat": system["format"],
        }
        manifest_bytes = (json.dumps(box, indent=2) + "\n").encode("utf-8")

        part = output.parent / (output.name + ".part")
        try:
            with zipfile.ZipFile(part, "w", zipfile.ZIP_STORED, allowZip64=True) as zf:
                info = zipfile.ZipInfo("manifest.json", date_time=(1980, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_STORED
                zf.writestr(info, manifest_bytes)
                for entry_name, staged in (("system.img", system), ("vendor.img", vendor)):
                    if staged is None:
                        continue
                    info = zipfile.ZipInfo(entry_name, date_time=(1980, 1, 1, 0, 0, 0))
                    info.compress_type = zipfile.ZIP_STORED
                    info.file_size = staged["size"]
                    info.compress_size = staged["size"]
                    info.CRC = staged["crc32"]
                    with staged["staged"].open("rb") as src, zf.open(info, "w", force_zip64=True) as dst:
                        shutil.copyfileobj(src, dst, BUFFER)
            part.replace(output)
        except BaseException:
            part.unlink(missing_ok=True)
            raise
    return box


# --------------------------------------------------------------------- cli --


def load_manifest(args, images_dir: Path) -> dict:
    flags_given = any(
        value is not None
        for value in (args.name, args.android_version, args.api_level, args.abi)
    )
    if args.manifest:
        if flags_given:
            raise BoxError("Use either --manifest FILE or --name/--android-version/--api-level/--abi, not both.")
        path = Path(args.manifest)
        try:
            text = path.read_text(encoding="utf-8")
        except OSError as exc:
            raise BoxError(f"Could not read the manifest {path}: {exc.strerror or exc}") from None
        return parse_manifest_text(text)

    default_manifest = images_dir / "gsi-manifest.json"
    if not flags_given and default_manifest.is_file():
        return parse_manifest_text(default_manifest.read_text(encoding="utf-8"))

    missing = [
        flag
        for flag, value in (
            ("--name", args.name),
            ("--android-version", args.android_version),
            ("--api-level", args.api_level),
            ("--abi", args.abi),
        )
        if value is None
    ]
    if missing:
        raise BoxError(
            "Missing manifest fields: "
            + ", ".join(missing)
            + ". Provide --manifest FILE or --name, --android-version, --api-level and --abi."
        )
    api_text = str(args.api_level).strip()
    if not re.fullmatch(r"-?[0-9]+", api_text):
        raise BoxError("The manifest field 'apiLevel' must be a whole number, for example 33.")
    return validate_manifest(
        {
            "name": args.name,
            "androidVersion": args.android_version,
            "apiLevel": int(api_text),
            "abis": args.abi,
            "description": args.description or "",
        }
    )


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("images", help="folder holding system.img and optionally vendor.img and gsi-manifest.json")
    parser.add_argument("output", help="the .vrom file to write")
    parser.add_argument("--manifest", help="gsi-manifest.json with name, androidVersion, apiLevel and abis")
    parser.add_argument("--name", help="display name of the box")
    parser.add_argument("--android-version", help="Android version, for example 13")
    parser.add_argument("--api-level", help="API level, for example 33")
    parser.add_argument("--abi", action="append", help="guest ABI (repeatable), for example arm64-v8a")
    parser.add_argument("--description", default="", help="optional description")
    args = parser.parse_args(argv)
    images_dir = Path(args.images)
    output = Path(args.output)
    try:
        if not images_dir.is_dir():
            raise BoxError(f"{images_dir} is not a folder")
        manifest = load_manifest(args, images_dir)
        build_box(images_dir, output, manifest)
    except BoxError as exc:
        print(f"make_gsi_box: error: {exc}", file=sys.stderr)
        return 3
    except OSError as exc:
        print(f"make_gsi_box: error: {exc}", file=sys.stderr)
        return 3
    print(f"Wrote {output} ({output.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
