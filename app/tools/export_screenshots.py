"""Export only one instrumented run's original PNGs and per-page measurements."""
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
parser.add_argument("--run-id", required=True)
args = parser.parse_args()
if not re.fullmatch(r"[A-Za-z0-9_-]+", args.run_id):
    raise ValueError("run-id may only contain letters, digits, underscores and hyphens")
base = [args.adb, "-s", args.device, "exec-out", "run-as", "com.group26.aicooking"]
remote = f"files/screenshots/{args.run_id}"
names = subprocess.check_output(base + ["ls", "-1", remote], text=True).splitlines()
if not names or any("run-as:" in name or "No such" in name for name in names):
    raise RuntimeError(f"No evidence for run {args.run_id}; old screenshot directories are never used as fallback")
args.output.mkdir(parents=True, exist_ok=True)
manifest = []
for name in sorted(names):
    if not re.fullmatch(r"[A-Za-z0-9_-]+\.png", name):
        continue
    target = args.output / name
    if target.exists():
        raise FileExistsError(f"Refusing to overwrite evidence: {target}")
    data = subprocess.check_output(base + ["cat", f"{remote}/{name}"])
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise RuntimeError(f"Invalid PNG: {name}")
    target.write_bytes(data)
    width, height = struct.unpack(">II", data[16:24])
    metadata_name = Path(name).with_suffix(".json").name
    metadata = json.loads(subprocess.check_output(base + ["cat", f"{remote}/{metadata_name}"], text=True))
    if metadata.get("runId") != args.run_id:
        raise RuntimeError(f"Run ID mismatch in {metadata_name}")
    (args.output / metadata_name).write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
    manifest.append({"file": name, "width": width, "height": height, "bytes": len(data), "page": metadata})
if not manifest:
    raise RuntimeError("No PNGs in the requested run")
manifest_path = args.output / "manifest.json"
if manifest_path.exists():
    raise FileExistsError(manifest_path)
manifest_path.write_text(json.dumps({"runId": args.run_id, "screenshots": manifest}, indent=2) + "\n", encoding="utf-8")
print(f"Exported {len(manifest)} unchanged screenshots from {args.run_id} to {args.output}")
