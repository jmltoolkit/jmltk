#!/usr/bin/env python3
"""Regression probe: the stdio language server must answer and stay alive.

The launcher used to read the protocol on the daemon threads of the common pool, so the JVM
exited right after `initialize`. This probe starts the installed binary, performs one request,
and requires a response before the process may end.
"""
import json
import os
import queue
import signal
import subprocess
import sys
import threading
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
BIN = ROOT / "tools/cli/build/install/jmltk/bin"
WORKSPACE = ROOT / "tools/lsp/workspace"
TIMEOUT = 90


def kill_process_tree(proc):
    """Kill the server and the wrapper/interpreter processes it spawned."""
    if os.name == "nt":
        try:
            subprocess.run(
                ["taskkill", "/F", "/T", "/PID", str(proc.pid)],
                capture_output=True,
                timeout=10,
            )
        except Exception:
            pass
        try:
            proc.kill()
        except OSError:
            pass
    else:
        try:
            os.killpg(proc.pid, signal.SIGKILL)
        except (ProcessLookupError, PermissionError, OSError):
            pass
        try:
            proc.kill()
        except OSError:
            pass
    try:
        proc.wait(timeout=5)
    except Exception:
        pass


def start_server():
    if os.name == "nt":
        cmd = ["cmd", "/c", str(BIN / "jmltk-lsp.bat"), "--stdio"]
    else:
        cmd = [str(BIN / "jmltk-lsp"), "--stdio"]
    popen_kwargs = dict(
        stdin=subprocess.PIPE,
        stdout=subprocess.PIPE,
        # Ignore and discard diagnostics so a verbose server can never block on
        # a full stderr pipe.
        stderr=subprocess.DEVNULL,
        cwd=ROOT,
    )
    if os.name == "nt":
        popen_kwargs["creationflags"] = getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0)
    else:
        popen_kwargs["start_new_session"] = True
    return subprocess.Popen(cmd, **popen_kwargs)


def send(proc, message):
    body = json.dumps(message).encode()
    proc.stdin.write(b"Content-Length: %d\r\n\r\n" % len(body) + body)
    proc.stdin.flush()


def frame_reader(stream, messages):
    try:
        while True:
            length = None
            while True:
                line = stream.readline()
                if not line:
                    messages.put(None)
                    return
                line = line.decode()
                if line in ("\r\n", "\n"):
                    break
                if ":" not in line:
                    raise RuntimeError(f"malformed LSP header: {line!r}")
                key, value = line.split(":", 1)
                if key.lower() == "content-length":
                    try:
                        length = int(value.strip())
                    except ValueError as error:
                        raise RuntimeError(f"invalid Content-Length: {value!r}") from error
                    if length < 0:
                        raise RuntimeError(f"invalid Content-Length: {value!r}")
            if length is None:
                raise RuntimeError("missing Content-Length header")
            payload = stream.read(length)
            if len(payload) != length:
                raise RuntimeError(f"truncated message: expected {length} bytes, got {len(payload)}")
            messages.put(json.loads(payload))
    except Exception as error:  # noqa: BLE001 - reported by the probe
        messages.put(error)


def await_response(messages, request_id):
    while True:
        message = messages.get(timeout=TIMEOUT)
        if message is None:
            raise RuntimeError("the server closed the stream before answering")
        if isinstance(message, Exception):
            raise RuntimeError(f"cannot read the server stream: {message}")
        if message.get("id") == request_id:
            if "error" in message:
                raise RuntimeError(f"request failed: {message['error']}")
            return message["result"]


def main():
    proc = start_server()
    messages = queue.Queue()
    threading.Thread(target=frame_reader, args=(proc.stdout, messages), daemon=True).start()
    try:
        send(proc, {
            "jsonrpc": "2.0",
            "id": 1,
            "method": "initialize",
            "params": {
                "processId": None,
                "rootUri": WORKSPACE.as_uri(),
                "capabilities": {},
            },
        })
        result = await_response(messages, 1)
        capabilities = result.get("capabilities", {})
        if capabilities.get("hoverProvider") is not True:
            raise RuntimeError(f"unexpected capabilities: {capabilities}")
        # The process must still be alive after answering; the old launcher had already exited.
        if proc.poll() is not None:
            raise RuntimeError(f"the server exited early with {proc.returncode}")
        send(proc, {"jsonrpc": "2.0", "method": "initialized", "params": {}})
        send(proc, {"jsonrpc": "2.0", "id": 2, "method": "shutdown"})
        await_response(messages, 2)
        send(proc, {"jsonrpc": "2.0", "method": "exit"})
        proc.wait(timeout=TIMEOUT)
        print("lsp stdio server: ok")
    except Exception as error:  # noqa: BLE001 - the probe's whole purpose
        print(f"lsp stdio server: FAILED: {error}", file=sys.stderr)
        return 1
    finally:
        if proc.poll() is None:
            kill_process_tree(proc)
    return 0


if __name__ == "__main__":
    sys.exit(main())
