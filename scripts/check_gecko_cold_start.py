#!/usr/bin/env python3
"""Check an installed Candy Gecko build on a dedicated Android emulator."""

from __future__ import annotations

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import os
import re
import subprocess
from threading import Event, Thread
import time


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("serial", help="Dedicated Android emulator serial")
    parser.add_argument("--package", default="dev.sk2andy.materialbrowser.linkpeek")
    parser.add_argument("--timeout", type=int, default=120, help="Seconds allowed for first paint")
    parser.add_argument("--settle", type=int, default=5, help="Seconds between JS callbacks")
    args = parser.parse_args()
    if not re.fullmatch(r"dev\.sk2andy\.materialbrowser(?:\.\w+)*", args.package):
        parser.error("Expected a Candy application ID")
    os.environ["ANDROID_SERIAL"] = args.serial

    def shell(*command: str) -> str:
        return subprocess.check_output(
            ["adb", "-s", args.serial, "shell", *command], text=True, timeout=30
        ).strip()

    if shell("getprop", "ro.kernel.qemu") != "1":
        parser.error("Select an Android emulator")

    def process_id() -> str:
        return shell("pidof", args.package, "||", "true")

    def events() -> set[str]:
        log = shell("logcat", "-d", "-b", "events", "-v", "epoch", "-s", "am_crash:I", "am_anr:I")
        return {line for line in log.splitlines() if args.package in line}

    ready, alive = Event(), Event()

    class Page(BaseHTTPRequestHandler):
        def log_message(self, *args: object) -> None:
            pass

        def do_GET(self) -> None:
            if self.path != "/start":
                self.send_error(404)
                return
            self.send_response(200)
            self.send_header("Content-Type", "text/html")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(f"""<!doctype html><title>Candy cold start</title>
                <p>Cold start</p><script>
                requestAnimationFrame(() => requestAnimationFrame(() => {{
                    if (!CSS.supports("-moz-user-select", "none")) return;
                    fetch("/ready", {{method: "POST"}});
                    setTimeout(() => fetch("/alive", {{method: "POST"}}), {args.settle * 1000});
                }}));
                </script>""".encode())

        def do_POST(self) -> None:
            self.send_response(204)
            self.end_headers()
            if self.path == "/ready":
                ready.set()
            elif self.path == "/alive":
                alive.set()

    with ThreadingHTTPServer(("127.0.0.1", 0), Page) as server:
        Thread(target=server.serve_forever, daemon=True).start()
        try:
            url = f"http://10.0.2.2:{server.server_port}/start"
            shell("am", "force-stop", args.package)
            before = events()
            shell("am", "start", "-a", "android.intent.action.VIEW", "-d", url, "-p", args.package)
            started = time.monotonic()
            deadline = started + args.timeout
            pid = ""
            while not pid and time.monotonic() < deadline:
                pid = process_id()
                if not pid:
                    time.sleep(0.2)
            if not pid:
                raise SystemExit("Candy did not start")
            print(f"Cold start PID {pid}", flush=True)
            for callback, until in [(ready, deadline), (alive, deadline + args.settle)]:
                while not callback.wait(1):
                    if process_id() != pid:
                        raise SystemExit("Candy exited or restarted")
                    if time.monotonic() > until:
                        raise SystemExit("Missing Gecko JS callback")
                state = "ready" if callback is ready else "alive"
                print(f"JS {state} after {time.monotonic() - started:.1f}s", flush=True)
            if process_id() != pid or events() - before:
                raise SystemExit("Candy restarted, crashed or stopped responding")
        finally:
            server.shutdown()
    print(f"Stable PID {pid}, no crash or ANR")


if __name__ == "__main__":
    main()
