"""Run emulator UI checks and preserve their original screenshots and output.

Requires built debug/test APKs and an existing Android emulator. Font changes are restored.
"""
import argparse
from pathlib import Path
import subprocess
import sys

parser = argparse.ArgumentParser()
parser.add_argument("--adb", required=True)
parser.add_argument("--device", required=True)
parser.add_argument("--output", type=Path, required=True)
parser.add_argument("--large-font", action="store_true")
args = parser.parse_args()
if not args.device.startswith("emulator-"):
    raise ValueError("This helper changes emulator display settings; select an emulator device.")
project = Path(__file__).resolve().parents[1]
base = [args.adb, "-s", args.device]

def adb(*parts):
    return subprocess.check_output(base + list(parts), text=True, encoding="utf-8", errors="replace").strip()

print(adb("install", "-r", str(project / "app/build/outputs/apk/debug/app-debug.apk")), flush=True)
print(adb("install", "-r", str(project / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")), flush=True)
original_font = adb("shell", "settings", "get", "system", "font_scale")
original_keyboard = adb("shell", "settings", "get", "secure", "show_ime_with_hard_keyboard")
suffix = "-large-font" if args.large_font else ""
args.output.mkdir(parents=True, exist_ok=True)
try:
    adb("shell", "settings", "put", "secure", "show_ime_with_hard_keyboard", "1")
    if args.large_font:
        adb("shell", "settings", "put", "system", "font_scale", "1.3")
    result = adb("shell", "am", "instrument", "-w", "-e", "screenshotSuffix", suffix or "-standard",
                 "com.group26.aicooking.test/androidx.test.runner.AndroidJUnitRunner")
    (args.output / f"instrumentation{suffix or '-standard'}.txt").write_text(result + "\n", encoding="utf-8")
    print(result, flush=True)
    if "OK (4 tests)" not in result:
        raise RuntimeError("Instrumentation did not pass all four tests; see the saved log.")
    subprocess.run([sys.executable, str(project / "tools/export_screenshots.py"), "--adb", args.adb,
                    "--device", args.device, "--output", str(args.output)], check=True)
finally:
    if original_keyboard == "null":
        adb("shell", "settings", "delete", "secure", "show_ime_with_hard_keyboard")
    else:
        adb("shell", "settings", "put", "secure", "show_ime_with_hard_keyboard", original_keyboard)
    if args.large_font:
        if original_font == "null":
            adb("shell", "settings", "delete", "system", "font_scale")
        else:
            adb("shell", "settings", "put", "system", "font_scale", original_font)
