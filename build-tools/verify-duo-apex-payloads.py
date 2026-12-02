"""Check packaged APEX filesystems against the known-booting Duo 2 image."""

import shutil
import struct
import subprocess
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile

DUO_BOOT_TESTED_EXT4_FEATURE_MASKS = (0x28, 0x42, 0x407b)


def debugfs(image, command):
    return subprocess.run(
        ["debugfs", "-R", command, str(image)],
        check=True, text=True, capture_output=True,
    ).stdout


def verify_payload(archive):
    with archive.open("apex_payload.img") as payload:
        block = payload.read(2048)[1024:]
    if block[56:58] != b"\x53\xef":
        if block[:4] == b"\xe2\xe1\xf5\xe0":
            incompat = struct.unpack_from("<I", block, 80)[0]
            raise ValueError(f"EROFS incompat={incompat:#x}, expected EXT4")
        raise ValueError("unrecognized payload filesystem")
    features = struct.unpack_from("<III", block, 92)
    for found, supported in zip(features, DUO_BOOT_TESTED_EXT4_FEATURE_MASKS):
        if found & ~supported:
            raise ValueError(f"unverified EXT4 feature bits {found & ~supported:#x}")
    return "/".join(hex(flags) for flags in features)


def inspect(image, scratch, staging=None):
    seen = set()
    with tempfile.TemporaryDirectory(dir=scratch) as directory:
        outer = Path(directory) / "outer.apex"
        inner = Path(directory) / "inner.apex"
        for partition in ("/system", "/system/system_ext", "/system/product"):
            root = partition + "/apex"
            for entry in debugfs(image, "ls -p " + root).splitlines():
                fields = entry.split("/")
                if len(fields) < 7 or not fields[5].endswith((".capex", ".apex")):
                    continue
                path = root + "/" + fields[5]
                outer.unlink(missing_ok=True)
                debugfs(image, f'dump "{path}" "{outer}"')
                try:
                    with ZipFile(outer) as archive:
                        if path.endswith(".capex"):
                            with archive.open("original_apex") as source, inner.open("wb") as target:
                                shutil.copyfileobj(source, target)
                            with ZipFile(inner) as original:
                                flags = verify_payload(original)
                        else:
                            flags = verify_payload(archive)
                except Exception as exc:
                    raise ValueError(f"{path}: {exc}") from exc
                print(f"{path} EXT4 {flags}", flush=True)
                seen.add(path)
    if "/system/apex/com.android.virt.apex" not in seen:
        raise ValueError("missing virtualization APEX")
    if not any(p.startswith("/system/system_ext/apex/") for p in seen):
        raise ValueError("missing system_ext APEXes")
    if staging is not None:
        expected = {
            "/system/" + p.relative_to(staging).as_posix()
            for directory in ("apex", "system_ext/apex", "product/apex")
            for p in (staging / directory).glob("*")
            if p.suffix in (".capex", ".apex")
        }
        if seen != expected:
            raise ValueError(f"APEX set differs from staging: {sorted(seen ^ expected)}")
    print(f"Verified {len(seen)} packaged APEX payloads.")


if __name__ == "__main__":
    inspect(*map(Path, sys.argv[1:]))
