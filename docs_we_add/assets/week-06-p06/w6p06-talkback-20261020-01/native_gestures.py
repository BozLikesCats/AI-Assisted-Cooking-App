"""One-run TalkBack evidence helper: emulator-console hardware touch, not input tap.

Coordinates are physical pixels for this run's 1080x2400 panel (screen capture is
1080x1920). No UiAutomation is started, so TalkBack is not suppressed.
"""
import json
import pathlib
import socket
import subprocess
import sys
import time

OUT = pathlib.Path(__file__).resolve().parent
ADB = r"C:\Users\27166\AppData\Local\Android\Sdk\platform-tools\adb.exe"
DEVICE = "emulator-5554"
action, name, *args = sys.argv[1:]
console = socket.create_connection(("127.0.0.1", 5554), timeout=5)
console.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)


def response():
    data = b""
    while not data.endswith(b"OK\r\n"):
        part = console.recv(4096)
        if not part:
            raise RuntimeError("Emulator console closed")
        data += part
        if b"KO:" in data:
            raise RuntimeError(data.decode())
    return data.decode()


def mouse(x, y, down):
    console.sendall(f"event mouse {int(x)} {int(y)} 0 {int(down)}\n".encode())
    response()


try:
    if "Authentication required" in response():
        token = (pathlib.Path.home() / ".emulator_console_auth_token").read_text().strip()
        console.sendall(("auth " + token + "\n").encode())
        response()
    if action in ("tap", "double"):
        x, y = map(int, args)
        mouse(x, y, 0)
        time.sleep(.05)
        for _ in range(2 if action == "double" else 1):
            mouse(x, y, 1)
            if action == "tap":
                mouse(x + 1, y + 1, 1)
            time.sleep(.5 if action == "tap" else .04)
            mouse(x, y, 0)
            time.sleep(.06)
    elif action == "gesture":
        points = [tuple(map(int, point.split(","))) for point in args]
        mouse(*points[0], 1)
        for start, end in zip(points, points[1:]):
            for i in range(1, 7):
                mouse(start[0] + (end[0] - start[0]) * i / 6,
                      start[1] + (end[1] - start[1]) * i / 6, 1)
                time.sleep(.015)
        mouse(*points[-1], 0)
    else:
        raise ValueError(action)
finally:
    console.close()
time.sleep(1.2)
with (OUT / f"{name}.png").open("wb") as image:
    subprocess.run([ADB, "-s", DEVICE, "exec-out", "screencap", "-p"], stdout=image, check=True)
with (OUT / "native-actions.jsonl").open("a", encoding="utf-8") as log:
    log.write(json.dumps({"action": action, "points": args, "screenshot": f"{name}.png"}) + "\n")
print(name)
