#!/usr/bin/env python3
"""Offline GPT rewrite yields debian_esp + debian_root (uses tests/fixtures dumps)."""
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TOOL = ROOT / "tools" / "gpt_split.py"
PRIM = ROOT / "tests" / "fixtures" / "gpt_primary.bin"
BAK = ROOT / "tests" / "fixtures" / "gpt_backup.bin"


def main() -> None:
    assert PRIM.is_file() and BAK.is_file(), "missing tests/fixtures GPT dumps"
    with tempfile.TemporaryDirectory() as td:
        out_p = Path(td) / "new_primary.bin"
        out_b = Path(td) / "new_backup.bin"
        r = subprocess.run(
            [
                sys.executable,
                str(TOOL),
                str(PRIM),
                str(BAK),
                str(out_p),
                str(out_b),
                "--android-gib",
                "128",
                "--esp-mib",
                "288",
            ],
            check=True,
            capture_output=True,
            text=True,
        )
        assert "debian_esp" in r.stdout
        assert "debian_root" in r.stdout
        assert out_p.stat().st_size == 6 * 4096
        assert out_b.stat().st_size == 5 * 4096
        blob = out_p.read_bytes()
        assert "debian_esp".encode("utf-16le") in blob
        assert "debian_root".encode("utf-16le") in blob
    print("ok")


if __name__ == "__main__":
    main()
