#!/usr/bin/env python3
"""One-time import of the anYemu source tree with the Zeal rename applied.

The Zeal repository starts as a fork of lwar780/anYemu (GPL-3.0) at a pinned
commit.  This script pulls that exact tree, renames the app to Zeal
(com.zeal.app), and commits the result.  It is idempotent: once tawcroot/ is
present it does nothing.
"""
import os
import pathlib
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request

UPSTREAM_TARBALL = "https://github.com/lwar780/anYemu/archive/a3504c6.tar.gz"
ROOT = pathlib.Path(__file__).resolve().parent.parent

REPLACEMENTS = [
    (b"com.hexadecinull.vineos", b"com.zeal.app"),
    (b"com/hexadecinull/vineos", b"com/zeal/app"),
    (b"com_hexadecinull_vineos", b"com_zeal_app"),
]


def copy_upstream() -> None:
    tmp = pathlib.Path(tempfile.mkdtemp(prefix="zeal-adopt-"))
    tgz = tmp / "upstream.tar.gz"
    print(f"Downloading {UPSTREAM_TARBALL}")
    urllib.request.urlretrieve(UPSTREAM_TARBALL, tgz)
    with tarfile.open(tgz) as tar:
        tar.extractall(tmp / "x")
    src = next((tmp / "x").iterdir())
    for p in src.rglob("*"):
        rel = p.relative_to(src)
        if rel.parts[0] == ".git":
            continue
        if rel.parts[:2] == (".github", "workflows"):
            # Keep the workflows that ship in the Zeal repository.
            continue
        dst = ROOT / rel
        if p.is_dir():
            dst.mkdir(parents=True, exist_ok=True)
        else:
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(p, dst, follow_symlinks=True)
    shutil.rmtree(tmp)


def rename_package() -> None:
    for base in (
        "app/src/main/java",
        "app/src/test/java",
        "app/src/androidTest/java",
        "app/src/main/aidl",
    ):
        old = ROOT / base / "com/hexadecinull/vineos"
        new = ROOT / base / "com/zeal/app"
        if old.exists():
            new.parent.mkdir(parents=True, exist_ok=True)
            if new.exists():
                shutil.rmtree(new)
            shutil.move(str(old), str(new))
        parent = ROOT / base / "com/hexadecinull"
        if parent.exists():
            shutil.rmtree(parent, ignore_errors=True)

    for p in ROOT.rglob("*"):
        if not p.is_file():
            continue
        rel = p.relative_to(ROOT)
        if rel.parts[0] in (".git", "build", ".gradle", "zeal"):
            continue
        try:
            data = p.read_bytes()
        except OSError:
            continue
        if b"\0" in data[:8000]:
            continue
        updated = data
        for old, new in REPLACEMENTS:
            updated = updated.replace(old, new)
        if updated != data:
            p.write_bytes(updated)

    settings = ROOT / "settings.gradle.kts"
    settings.write_text(
        settings.read_text().replace('rootProject.name = "Wayondroid"', 'rootProject.name = "Zeal"')
    )
    strings = ROOT / "app/src/main/res/values/strings.xml"
    strings.write_text(
        strings.read_text().replace(
            '<string name="app_name">Wayondroid</string>', '<string name="app_name">Zeal</string>'
        )
    )
    gradle = ROOT / "app/build.gradle.kts"
    lines = [ln for ln in gradle.read_text().splitlines(True) if "applicationIdSuffix" not in ln]
    gradle.write_text("".join(lines))


def commit() -> None:
    if os.environ.get("ZEAL_ADOPT_NO_GIT"):
        return
    run("git", "config", "user.name", "skoped")
    run("git", "config", "user.email", "skoped@users.noreply.github.com")
    self_workflow = ROOT / ".github/workflows/zeal-bootstrap.yml"
    if self_workflow.exists():
        self_workflow.unlink()
    run("git", "add", "-A")
    run("git", "commit", "-m", "Import anYemu source and rename app to Zeal (com.zeal.app)")
    run("git", "push", "origin", "HEAD:main")


def run(*args: str) -> None:
    print("+", " ".join(args))
    subprocess.run(args, cwd=ROOT, check=True)


def main() -> int:
    if (ROOT / "tawcroot/build.sh").exists():
        print("anYemu source is already present; nothing to adopt")
        return 0
    copy_upstream()
    rename_package()
    commit()
    return 0


if __name__ == "__main__":
    sys.exit(main())
