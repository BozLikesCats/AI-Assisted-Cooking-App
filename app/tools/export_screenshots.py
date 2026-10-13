"""Export original instrumented-test screenshots without altering images."""
import argparse
import json
from pathlib import Path
import re
import struct
import subprocess

parser = argparse.ArgumentParser()
parser.add_argument("--adb", required=True)
parser.add_argument("--device", required=True)
parser.add_argument("--output", required=True, type=Path)
args = parser.parse_args()
base = [args.adb, "-s", args.device, "exec-out", "run-as", "com.group26.aicooking"]
names = subprocess.check_output(base + ["ls", "-1", "files/screenshots"], text=True).splitlines()
if not names or any("run-as:" in name or "No such" in name for name in names):
    raise RuntimeError("Screenshots are unavailable. Install the APKs and run instrumentation directly before exporting; connectedDebugAndroidTest uninstalls the app afterwards.")
args.output.mkdir(parents=True, exist_ok=True)
manifest = []
for name in sorted(names):
    if not re.fullmatch(r"[a-zA-Z0-9_-]+\.png", name):
        continue
    data = subprocess.check_output(base + ["cat", f"files/screenshots/{name}"])
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise RuntimeError(f"Invalid PNG returned for {name}")
    (args.output / name).write_bytes(data)
    width, height = struct.unpack(">II", data[16:24])
    manifest.append({"file": name, "width": width, "height": height, "bytes": len(data)})
if not manifest:
    raise RuntimeError("No screenshot PNGs were found.")
(args.output / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
print(f"Exported {len(manifest)} unchanged PNG screenshots to {args.output}")
