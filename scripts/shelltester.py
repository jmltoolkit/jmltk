#!/usr/bin/env python3
"""
Compare shell command output with expected output.

File format:
---
run: <shell command>
ignoreStderr: true|false (optional, default: false)
exitCode: <int> (optional, default: 0)
timeout: <seconds> (optional, default: 300)
---

<expected output>
"""

import subprocess
import sys
import tempfile
import os
import shutil
import signal
from pathlib import Path

DEFAULT_TIMEOUT_SECONDS = 300


class CommandTimeoutError(Exception):
    """Raised when a shell test command exceeds its timeout."""

    def __init__(self, timeout_seconds: int, output: str):
        super().__init__(f"command timed out after {timeout_seconds}s")
        self.timeout_seconds = timeout_seconds
        self.output = output


def kill_process_tree(process: subprocess.Popen) -> None:
    """Kill [process] and every descendant without hanging on open pipes."""
    if os.name == 'nt':
        try:
            subprocess.run(
                ['taskkill', '/F', '/T', '/PID', str(process.pid)],
                capture_output=True,
                timeout=10
            )
        except Exception:
            pass
        try:
            process.kill()
        except OSError:
            pass
    else:
        # start_new_session=True makes the child a process-group/session leader,
        # so its pid is the pgid — even if the leader has already exited.
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except (ProcessLookupError, PermissionError, OSError):
            pass
        try:
            process.kill()
        except OSError:
            pass


def _as_text(data) -> str:
    if data is None:
        return ""
    if isinstance(data, bytes):
        return data.decode('utf-8', errors='replace')
    return data


def setup_utf8_stdio() -> None:
    """Accept Unicode on stdout/stderr regardless of the console encoding.

    The Windows console (and piped output) defaults to the ANSI codepage
    (e.g. cp1252), which cannot encode the emoji/checkmark markers used in
    the output and would raise UnicodeEncodeError.
    """
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding='utf-8', errors='replace')
        except (AttributeError, OSError, ValueError):
            pass


def resolve_windows_executable(command: str) -> str:
    """Give cmd.exe the explicit executable name on Windows.

    The test files invoke the installed CLI as ``bin/jmltk`` (the POSIX start
    script name). installDist also generates ``bin/jmltk.bat`` on Windows, and
    that is the variant cmd.exe can execute. A plain ``shutil.which`` lookup is
    not enough here: it returns the bare ``bin/jmltk`` file because that file
    exists too, after which cmd.exe fails to run a shell script without stdout.
    """
    if os.name != 'nt':
        return command
    head, sep, tail = command.partition(' ')
    # Prefer the platform start scripts over the bare POSIX script.
    for ext in ('.bat', '.cmd', '.exe'):
        resolved = shutil.which(os.path.normpath(head + ext))
        if resolved is not None:
            return resolved + (sep + tail if sep else '')
    return command


def normalize_output(text: str) -> str:
    """Normalize line endings and trailing newlines without stripping indentation."""
    if not text:
        return ""
    return text.replace("\r\n", "\n").replace("\r", "\n").rstrip("\n")


def parse_test_file(filepath: str) -> tuple[list[str], str, bool, bool, int, int]:
    """
    Parse a test file with YAML-like frontmatter.

    Returns:
        Tuple of (command_lines, expected_output, ignore_stderr, sort_output, timeout_seconds, expected_exit_code)
    """
    with open(filepath, 'r', encoding='utf-8') as f:
        content = f.read()
    
    # Find the frontmatter between --- markers
    if not content.startswith('---'):
        raise ValueError(f"File must start with '---': {filepath}")
    
    # Split on the closing ---
    parts = content.split('---', 2)
    if len(parts) < 2:
        raise ValueError(f"File must have closing '---': {filepath}")
    
    # Extract header content (between first and second ---)
    header_content = parts[1].strip()
    
    # Everything after the second --- is the expected output. Only the newline
    # separating the frontmatter and trailing newlines are removed; indentation
    # is significant for format comparisons.
    expected_output = normalize_output(parts[2].lstrip('\n')) if len(parts) > 2 else ""
    
    # Parse command lines and options from header
    command_lines = []
    ignore_stderr = False
    sort_output = False
    timeout_seconds = DEFAULT_TIMEOUT_SECONDS
    expected_exit_code = 0

    for line in header_content.split('\n'):
        line = line.strip()
        if line.startswith('run:'):
            # Extract the command after 'run:'
            cmd = line[4:].strip()
            if cmd:
                command_lines.append(cmd)
        elif line.startswith('ignoreStderr:'):
            # Parse ignoreStderr option
            value = line[13:].strip().lower()
            ignore_stderr = value in ('true', 'yes', '1')
        elif line.startswith('sortOutput:'):
            # Parse sortOutput option: compare the sorted line sets instead of the
            # exact byte stream. The `vcg` report arrives in solver-completion
            # order, which is nondeterministic across runs; the set of lines is
            # stable, so sorting accepts any completion order.
            value = line[11:].strip().lower()
            sort_output = value in ('true', 'yes', '1')
        elif line.startswith('exitCode:'):
            raw = line[9:].strip()
            try:
                expected_exit_code = int(raw)
            except ValueError:
                raise ValueError(
                    f"{filepath}: exitCode must be an integer, got {raw!r}"
                )
        elif line.startswith('timeout:'):
            raw = line[8:].strip()
            try:
                timeout_seconds = int(raw)
            except ValueError:
                timeout_seconds = 0
            if timeout_seconds <= 0:
                raise ValueError(
                    f"{filepath}: timeout must be a positive integer number of seconds, got {raw!r}"
                )
        elif line and command_lines:
            # Additional lines after 'run:' are part of the command
            command_lines.append(line)
    
    if not command_lines:
        raise ValueError(f"No 'run:' command found in header: {filepath}")
    
    return command_lines, expected_output, ignore_stderr, sort_output, timeout_seconds, expected_exit_code


def run_command(
    command_lines: list[str],
    ignore_stderr: bool = False,
    timeout_seconds: int = DEFAULT_TIMEOUT_SECONDS,
) -> tuple[str, int, str]:
    """Execute the command and return (stdout, exit code, raw stderr).

    The command runs in its own process group/session; on timeout the whole
    process tree is killed and [CommandTimeoutError] carries the partial output.
    """
    # Join command lines - each line after 'run:' could be arguments or continuation
    full_command = '\n'.join(command_lines)

    # Execute using shell (cmd.exe /c on Windows, /bin/sh elsewhere). Decode the
    # output as UTF-8: the CLI is a Java 21 process and the expected fixtures are
    # UTF-8, while the locale codec on Windows would be cp1252.
    popen_kwargs = dict(
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        encoding='utf-8',
        errors='replace',
    )
    if os.name == 'nt':
        popen_kwargs['creationflags'] = getattr(subprocess, 'CREATE_NEW_PROCESS_GROUP', 0)
    else:
        popen_kwargs['start_new_session'] = True
    process = subprocess.Popen(
        resolve_windows_executable(full_command),
        shell=True,
        **popen_kwargs
    )
    try:
        stdout, stderr = process.communicate(timeout=timeout_seconds)
    except subprocess.TimeoutExpired as initial_timeout:
        kill_process_tree(process)
        try:
            stdout, stderr = process.communicate(timeout=5)
        except subprocess.TimeoutExpired as leftover_timeout:
            # A descendant outside the killed process tree kept the pipes open.
            # Keep whatever output was captured before the deadline, reap the
            # leader, and close our ends so the suite never blocks.
            stdout = _as_text(leftover_timeout.output) or _as_text(initial_timeout.output)
            stderr = _as_text(leftover_timeout.stderr) or _as_text(initial_timeout.stderr)
            try:
                process.kill()
            except OSError:
                pass
            try:
                process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                pass
            for stream in (process.stdout, process.stderr):
                try:
                    stream.close()
                except Exception:
                    pass
        output = stdout or ""
        if not ignore_stderr and stderr:
            output += stderr
        raise CommandTimeoutError(timeout_seconds, normalize_output(output)) from None

    # Return stdout (and optionally stderr) for comparison
    output = stdout or ""
    if not ignore_stderr and stderr:
        output += stderr

    return normalize_output(output), process.returncode, (stderr or "").strip()


def collect_test_files(args: list[str]) -> list[Path]:
    """Collect all test files from arguments (files or directories)."""
    test_files = []
    for arg in args:
        path = Path(arg)
        if not path.exists():
            print(f"⚠️  {arg}: Not found, skipping")
            continue
        if path.is_file():
            test_files.append(path)
        elif path.is_dir():
            # Recursively find all test files in directory
            for file in path.rglob('*.txt'):
                if file.is_file():
                    test_files.append(file)
    return test_files


def compare_output(actual: str, expected: str, sort_output: bool = False) -> bool:
    """Compare actual output with expected output.

    Line endings and trailing newlines are normalized, while leading indentation
    is preserved because format fixtures depend on it. With sort_output the
    comparison sorts whole lines so nondeterministic solver-completion order does
    not fail the test.
    """
    actual = normalize_output(actual)
    expected = normalize_output(expected)
    if not sort_output:
        return actual == expected
    return sorted(actual.split('\n')) == sorted(expected.split('\n'))


def run_single_test(filepath: Path) -> tuple[bool, str]:
    """Run a single test file and return (passed, message)."""
    if not filepath.exists():
        return False, "File not found"
    
    try:
        command_lines, expected, ignore_stderr, sort_output, timeout_seconds, expected_exit_code = parse_test_file(str(filepath))
    except ValueError as e:
        return False, str(e)

    try:
        actual, returncode, stderr = run_command(command_lines, ignore_stderr, timeout_seconds)
    except CommandTimeoutError as e:
        actual_path = filepath.with_suffix(filepath.suffix + ".actual")
        actual_path.write_text(e.output, encoding='utf-8')
        message = f"FAILED (timeout after {e.timeout_seconds}s)"
        message += f"\n   Actual output written to: {actual_path}"
        return False, message
    except Exception as e:
        return False, f"Command execution failed: {e}"
    
    if returncode != expected_exit_code:
        actual_path = filepath.with_suffix(filepath.suffix + ".actual")
        actual_path.write_text(actual, encoding='utf-8')
        message = (
            f"FAILED (exit code {returncode}, expected {expected_exit_code})"
            f"\n   Actual output written to: {actual_path}"
        )
        if stderr:
            message += "\n" + '\n'.join(f"   stderr: {line}" for line in stderr.split('\n'))
        return False, message

    if compare_output(actual, expected, sort_output):
        return True, "PASSED"
    else:
        # Write actual output to file beside the test file
        actual_path = filepath.with_suffix(filepath.suffix + ".actual")
        actual_path.write_text(actual, encoding='utf-8')
        
        # Use diff for better output visualization
        with tempfile.NamedTemporaryFile(mode='w', suffix='.expected', encoding='utf-8', delete=False) as exp_file:
            exp_file.write(expected)
            exp_path = exp_file.name
        with tempfile.NamedTemporaryFile(mode='w', suffix='.actual', encoding='utf-8', delete=False) as act_file:
            act_file.write(actual)
            act_path = act_file.name
        
        diff_output = ""
        try:
            diff_result = subprocess.run(
                ['diff', '-u', exp_path, act_path],
                capture_output=True,
                text=True,
                encoding='utf-8',
                errors='replace'
            )
            diff_output = diff_result.stdout
        finally:
            os.unlink(exp_path)
            os.unlink(act_path)
        
        message = f"FAILED (exit code {returncode})"
        if stderr:
            message += "\n" + '\n'.join(f"   stderr: {line}" for line in stderr.split('\n'))
        message += f"\n   Actual output written to: {actual_path}\n   Diff:\n" + '\n'.join(f"   {line}" for line in diff_output.split('\n'))
        return False, message


def main():
    setup_utf8_stdio()
    if len(sys.argv) < 2:
        print("Usage: shelltester.py <test_file|directory> [test_file|directory ...]")
        print("\nTest file format:")
        print("---")
        print("run: <shell command>")
        print("ignoreStderr: true|false (optional, default: false)")
        print("exitCode: <int> (optional, default: 0)")
        print("sortOutput: true|false (optional, default: false; compare sorted lines)")
        print(f"timeout: <seconds> (optional, default: {DEFAULT_TIMEOUT_SECONDS})")
        print("---")
        print("<expected output>")
        sys.exit(1)
    
    # Collect all test files from arguments (files and directories)
    test_files = collect_test_files(sys.argv[1:])
    
    if not test_files:
        print("No test files found")
        sys.exit(1)
    
    passed = 0
    failed = 0
    
    for filepath in test_files:
        # Skip files that don't look like test files (no --- header)
        try:
            with open(filepath, 'r', encoding='utf-8') as f:
                first_line = f.readline().strip()
                if not first_line.startswith('---'):
                    continue
        except:
            continue
        
        success, message = run_single_test(filepath)
        
        if success:
            print(f"✅ {filepath}: PASSED")
            passed += 1
        else:
            print(f"❌ {filepath}: {message}")
            failed += 1
    
    print(f"\nResults: {passed} passed, {failed} failed out of {passed + failed} tests")
    sys.exit(0 if failed == 0 else 1)


if __name__ == '__main__':
    main()
