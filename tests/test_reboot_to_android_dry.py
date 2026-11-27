#!/usr/bin/env python3
"""Seam: reboot-to-android --dry-run refuses missing helper and prints target slot."""
import os
import subprocess
import tempfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / "switchers" / "debian" / "reboot-to-android"


def main() -> None:
    env = os.environ.copy()
    env["Y700_SLOTCTL"] = "/nonexistent/y700-slotctl"
    r = subprocess.run([str(SCRIPT), "--dry-run"], capture_output=True, text=True, env=env)
    assert r.returncode != 0
    assert "missing" in (r.stderr + r.stdout).lower()

    with tempfile.TemporaryDirectory() as td:
        helper = Path(td) / "y700-slotctl"
        helper.write_text("#!/bin/sh\necho ok\n")
        helper.chmod(0o755)
        env["Y700_SLOTCTL"] = str(helper)
        r = subprocess.run([str(SCRIPT), "--dry-run"], capture_output=True, text=True, env=env, check=True)
        assert "target slot A" in r.stdout
        assert "to-android" in r.stdout
    print("test_reboot_to_android_dry: PASS")


if __name__ == "__main__":
    main()
