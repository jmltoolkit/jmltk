#!/usr/bin/env python3
"""Tests for shelltester.py's timeout handling and frontmatter parsing."""

import os
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import shelltester


def _write_fixture(directory: Path, header: str, expected: str = "") -> Path:
    path = directory / "case.txt"
    path.write_text(f"---\n{header}\n---\n{expected}", encoding="utf-8")
    return path


def _pid_alive(pid: int) -> bool:
    if os.name == "nt":
        result = subprocess.run(
            ["tasklist", "/FI", f"PID eq {pid}", "/NH"],
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        return str(pid) in result.stdout
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    stat = Path(f"/proc/{pid}/stat")
    if stat.exists():
        try:
            state = stat.read_text().rsplit(")", 1)[1].split()[0]
            return state != "Z"
        except (OSError, IndexError):
            pass
    return True


class ShellTesterTimeoutTest(unittest.TestCase):
    def test_parse_default_timeout(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_fixture(Path(tmp), "run: echo hello")
            command_lines, _, _, _, timeout = shelltester.parse_test_file(str(path))
            self.assertEqual(command_lines, ["echo hello"])
            self.assertEqual(shelltester.DEFAULT_TIMEOUT_SECONDS, 300)
            self.assertEqual(timeout, 300)

    def test_parse_custom_timeout(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = _write_fixture(Path(tmp), "run: echo hello\ntimeout: 7")
            self.assertEqual(shelltester.parse_test_file(str(path))[4], 7)

    def test_parse_rejects_non_positive_or_non_integer_timeout(self):
        for value in ("0", "-1", "soon"):
            with self.subTest(value=value), tempfile.TemporaryDirectory() as tmp:
                path = _write_fixture(Path(tmp), f"run: echo hello\ntimeout: {value}")
                with self.assertRaisesRegex(ValueError, "timeout") as ctx:
                    shelltester.parse_test_file(str(path))
                self.assertIn(str(path), str(ctx.exception))

    def test_run_command_returns_normal_output(self):
        output, returncode, stderr = shelltester.run_command(["echo hello"])
        self.assertEqual(output, "hello")
        self.assertEqual(returncode, 0)
        self.assertEqual(stderr, "")

    def test_run_command_times_out_and_kills_the_process_tree(self):
        with tempfile.TemporaryDirectory() as tmp:
            script = Path(tmp) / "sleep.py"
            pid_file = Path(tmp) / "pid.txt"
            script.write_text(
                "import os, sys, time\n"
                "print('partial-output', flush=True)\n"
                "open(sys.argv[1], 'w', encoding='utf-8').write(str(os.getpid()))\n"
                "time.sleep(30)\n",
                encoding="utf-8",
            )
            command = f'"{sys.executable}" "{script}" "{pid_file}"'
            started = time.monotonic()
            with self.assertRaises(shelltester.CommandTimeoutError) as ctx:
                shelltester.run_command([command], timeout_seconds=1)
            elapsed = time.monotonic() - started
            self.assertLess(elapsed, 10, f"timeout took {elapsed:.1f}s")
            self.assertEqual(ctx.exception.timeout_seconds, 1)
            self.assertIn("partial-output", ctx.exception.output)
            pid = int(pid_file.read_text(encoding="utf-8"))
            deadline = time.monotonic() + 5
            while time.monotonic() < deadline and _pid_alive(pid):
                time.sleep(0.1)
            self.assertFalse(_pid_alive(pid), f"child process {pid} survived the timeout")

    def test_run_single_test_reports_timeout_and_writes_partial_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            script = Path(tmp) / "sleep.py"
            script.write_text(
                "import time\nprint('partial-output', flush=True)\ntime.sleep(30)\n",
                encoding="utf-8",
            )
            path = _write_fixture(
                Path(tmp),
                f'run: "{sys.executable}" "{script}"\ntimeout: 1',
                "expected-output",
            )
            ok, message = shelltester.run_single_test(path)
            self.assertFalse(ok)
            self.assertIn("FAILED (timeout after 1s)", message)
            actual = path.with_suffix(path.suffix + ".actual")
            self.assertTrue(actual.exists())
            self.assertIn("partial-output", actual.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
