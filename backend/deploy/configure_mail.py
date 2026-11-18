"""Run interactively as root on the server; credentials never enter shell history."""
import getpass
import os
from pathlib import Path
import re
import subprocess
import tempfile


def main():
    if os.geteuid() != 0:
        raise SystemExit("Run this command with sudo on the account server.")
    path = Path("/etc/group26-account.env")
    current = path.read_text()
    password = "".join(getpass.getpass("Gmail app password (hidden; not your normal password): ").split())
    if not re.fullmatch(r"[A-Za-z0-9]{16}", password):
        raise SystemExit("Expected a 16-character app password. Configuration was not changed.")
    if not re.search(r"^SMTP_PASSWORD=.*$", current, re.MULTILINE):
        raise SystemExit("SMTP_PASSWORD entry missing. Configuration was not changed.")
    updated = re.sub(r"^SMTP_PASSWORD=.*$", "SMTP_PASSWORD=" + password, current, flags=re.MULTILINE)
    descriptor, temporary = tempfile.mkstemp(prefix=".group26-account-", dir=path.parent)
    try:
        with os.fdopen(descriptor, "w") as output:
            output.write(updated)
            output.flush()
            os.fsync(output.fileno())
        os.chmod(temporary, 0o600)
        os.replace(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)
    subprocess.run(["systemctl", "restart", "group26-account"], check=True)
    print("Mail credentials saved privately and account service restarted. No email has been sent yet.")


if __name__ == "__main__":
    main()
