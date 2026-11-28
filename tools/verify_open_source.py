#!/usr/bin/env python3
"""Verify license, attribution, modification notices, and forbidden assets."""

from __future__ import annotations

import argparse
import io
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

REQUIRED_LEGAL = {
    "assets/legal/LICENSE.txt",
    "assets/legal/NOTICE.txt",
    "assets/legal/THIRD_PARTY.md",
    "assets/legal/MODIFICATIONS.md",
    "assets/legal/MODIFIED_FILES.md",
    "assets/legal/licenses/Apache-2.0.txt",
    "assets/legal/licenses/BlackReflection-NOTICE.txt",
    "assets/legal/licenses/FreeReflection-LICENSE.txt",
    "assets/legal/licenses/toml4j-LICENSE.txt",
    "assets/legal/licenses/xDL-LICENSE.txt",
}

FORBIDDEN_SUFFIXES = {".p12", ".pfx", ".jks", ".keystore", ".pk8", ".pem", ".key"}
FORBIDDEN_PARTS = {"clone_signing.p12", "junit.jar"}


def fail(message: str) -> None:
    raise ValueError(message)


def check_names(label: str, names: set[str]) -> None:
    for name in sorted(names):
        lowered = name.lower()
        path = Path(lowered)
        if path.suffix in FORBIDDEN_SUFFIXES:
            fail(f"{label}: forbidden private-key asset {name}")
        if path.name in FORBIDDEN_PARTS:
            fail(f"{label}: forbidden asset {name}")


def check_legal_content(label: str, archive: zipfile.ZipFile) -> None:
    required_markers = {
        "assets/legal/LICENSE.txt": (
            "yyhh604",
            "MultiSpace Non-Commercial License 1.0",
            "禁止商业收费和变现",
        ),
        "assets/legal/NOTICE.txt": ("MultiSpace 原作者：yyhh604",),
        "assets/legal/MODIFIED_FILES.md": (
            "yyhh604",
            "被修改、新增和删除",
        ),
    }
    for name, markers in required_markers.items():
        try:
            text = archive.read(name).decode("utf-8")
        except KeyError:
            fail(f"{label}: missing legal asset {name}")
        except UnicodeDecodeError as error:
            fail(f"{label}: {name} is not UTF-8: {error}")
        for marker in markers:
            if marker not in text:
                fail(f"{label}: {name} missing required marker {marker!r}")


def check_apk(path: Path, *, manager: bool) -> None:
    if not path.is_file():
        fail(f"APK not found: {path}")
    try:
        with zipfile.ZipFile(path) as apk:
            names = set(apk.namelist())
            check_names(str(path), names)
            missing = REQUIRED_LEGAL - names
            if missing:
                fail(f"{path}: missing legal assets: {', '.join(sorted(missing))}")
            check_legal_content(str(path), apk)

            if manager:
                template_name = "assets/clonehost-template.apk"
                if template_name not in names:
                    fail(f"{path}: missing {template_name}")
                template = apk.read(template_name)
                with zipfile.ZipFile(io.BytesIO(template)) as host:
                    host_names = set(host.namelist())
                    check_names(f"{path}!{template_name}", host_names)
                    host_missing = REQUIRED_LEGAL - host_names
                    if host_missing:
                        fail(
                            f"{path}!{template_name}: missing legal assets: "
                            + ", ".join(sorted(host_missing))
                        )
                    check_legal_content(f"{path}!{template_name}", host)
    except zipfile.BadZipFile as error:
        fail(f"{path}: invalid ZIP/APK: {error}")

    print(f"OK {path}")


def check_source_tree() -> None:
    forbidden_files = [
        ROOT / "engine/blackbox/src/main/assets/junit.jar",
        ROOT / "licenses/Bundled-JUnit-LICENSE.txt",
        ROOT / "licenses/CPL-1.0.txt",
    ]
    present = [str(path.relative_to(ROOT)) for path in forbidden_files if path.exists()]
    if present:
        fail("obsolete source assets remain: " + ", ".join(present))

    signing_dir = ROOT / "signing"
    if signing_dir.exists():
        for path in signing_dir.rglob("*"):
            if path.is_file() and path.suffix.lower() in FORBIDDEN_SUFFIXES:
                fail(f"private signing material in source tree: {path.relative_to(ROOT)}")

    required_docs = [
        "LICENSE",
        "NOTICE",
        "THIRD_PARTY.md",
        "MODIFICATIONS.md",
        "MODIFIED_FILES.md",
        "licenses/Apache-2.0.txt",
    ]
    missing_docs = [name for name in required_docs if not (ROOT / name).is_file()]
    if missing_docs:
        fail("missing legal documents: " + ", ".join(missing_docs))

    source_markers = {
        "LICENSE": ("yyhh604", "MultiSpace Non-Commercial License 1.0", "禁止商业收费和变现"),
        "NOTICE": ("MultiSpace 原作者：yyhh604",),
        "MODIFIED_FILES.md": ("yyhh604", "被修改、新增和删除"),
    }
    for name, markers in source_markers.items():
        text = (ROOT / name).read_text(encoding="utf-8")
        for marker in markers:
            if marker not in text:
                fail(f"{name}: missing required marker {marker!r}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apks", nargs="+", type=Path, help="manager APK(s) to inspect")
    args = parser.parse_args()

    try:
        check_source_tree()
        for apk in args.apks:
            check_apk(apk, manager=True)
    except ValueError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
