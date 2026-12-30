"""End-to-end JVMRTDP acceptance suite. Only targets the subprocess it creates."""
import argparse
from contextlib import contextmanager
import hashlib
import json
import os
from pathlib import Path
import platform
import queue
import re
import subprocess as sp
import sys
import tempfile
import threading
import time
import zipfile

ROOT = Path(__file__).resolve().parents[2]
VERSION = (ROOT / "VERSION").read_text().strip()
JAR = ROOT / "build/libs" / f"JVMRTDP-{VERSION}.jar"
JAVA = ["java", "-jar", str(JAR)]
OWNER = "fixture.OrderService"
DESC = "(IILjava/lang/String;)I"
sys.path.insert(0, str(ROOT / "sdk/python"))
import diagnostics


def require(ok, detail):
    if not ok:
        raise AssertionError(detail)


def report(*msg):
    print(*msg, flush=True)


def native(folder):
    key, name = {"Windows": ("windows", "jvmrtdp-agent.dll"),
                 "Linux": ("linux", "libjvmrtdp-agent.so"),
                 "Darwin": ("macos", "libjvmrtdp-agent.dylib")}[platform.system()]
    arch = platform.machine().lower()
    arch = {"amd64": "x86_64", "arm64": "aarch64"}.get(arch, arch)
    with zipfile.ZipFile(JAR) as jar:
        return jar.extract(f"natives/{key}-{arch}/{name}", folder)


class Lines:
    """Keep JVM stdout and stderr drained even when an assertion fails."""
    def __init__(self, command, folder):
        self.proc = sp.Popen(command, cwd=folder, stdin=sp.PIPE, stdout=sp.PIPE, stderr=sp.STDOUT)
        self.output = queue.Queue()
        threading.Thread(target=self.read, daemon=True).start()

    def read(self):
        for line in self.proc.stdout:
            self.output.put(line.decode("utf8", errors="replace").rstrip())
        self.output.put(None)

    def send(self, line):
        self.proc.stdin.write((line + "\n").encode())
        self.proc.stdin.flush()

    def until(self, match, seconds=35):
        end = time.monotonic() + seconds
        lines = []
        while True:
            try:
                line = self.output.get(timeout=max(0, end - time.monotonic()))
            except queue.Empty:
                raise AssertionError(f"timeout waiting for {match}: {lines[-8:]}") from None
            require(line is not None, f"EOF waiting for {match}: {lines[-8:]}")
            if re.fullmatch(match, line):
                return "\n".join(lines), line
            lines.append(line)

    def finish(self):
        self.proc.stdin.close()
        require(self.proc.wait(15) == 0, f"JVM exit {self.proc.returncode}")

    def close(self):
        if self.proc.poll() is None:
            self.proc.kill()
            self.proc.wait(10)
        self.proc.stdin.close()
        self.proc.stdout.close()


@contextmanager
def shop(folder):
    command = ["java", "-XX:+EnableDynamicAgentLoading", "--enable-native-access=ALL-UNNAMED",
               "-agentpath:" + native(folder), "-cp", str(folder), OWNER]
    target = Lines(command, folder)
    try:
        target.until("READY")
        target.send("warm 1 100")
        target.until("warm SETTLED 100")
        yield target
        target.send("quit")
        target.until("STOPPED", 10)
        target.finish()
    finally:
        target.close()


def cli(folder, target):
    shell = Lines(JAVA + ["attach", str(target.proc.pid)], folder)
    marker = "fixture-command-complete"

    def cmd(line, expect="", allow_error=False):
        shell.send(line + "\necho " + marker)
        out, _ = shell.until(marker)
        if not allow_error:
            require(not re.search(r"(?im)^(?:error|usage:|command failed|unknown command|exception)", out),
                    (line, out[:900]))
        require(expect in out, (line, expect, out[:1000]))
        return out

    events = []

    def stop(method, reason=""):
        deadline = time.monotonic() + 10
        while True:
            state = cmd("debugger status")
            if method in state and reason in state:
                summary = state.splitlines()[0].split(" thread=")[0]
                events.append(summary)
                report("STOP", summary)
                return state
            require(time.monotonic() < deadline, (method, reason, state))
            time.sleep(.05)

    try:
        cmd("ping", "pong")
        cmd("help invoke", "substring")
        cmd("dbg step --help", "single_step")
        cmd("/help /where", "debugger status")
        cmd("var label = \"orders\";", "orders")
        cmd("/methods label sub", "substring(int, int)")
        cmd("var original = label", "orders")
        cmd("var count = label.length()", "6")
        cmd("label = label.substring(1)", "rders")
        cmd("java.lang.Math.max(count, 10)", "10")
        cmd("/vars", "count")
        cmd("var buffer = new java.lang.StringBuilder()", "StringBuilder")
        cmd('buffer.append("abc")')
        cmd("buffer.length()", "==> 3")
        cmd("var basket = new fixture.OrderService$Cart()", "Cart")
        cmd("basket.quantity = count", "==> 6")
        cmd("basket.quantity", "==> 6")
        cmd("/drop basket")
        cmd("/drop buffer", "Released")
        cmd("/drop label", "Released")
        cmd("original.length()", "==> 6")
        cmd("/drop original")
        cmd("/drop count")
        cmd("/vars", "No variables")
        report("PASS expressions, overload resolution, help and workspace cleanup")
        cmd("native", "jvmrtdp-agent/" + VERSION)
        cmd("jvmti phase", "LIVE")
        cmd("debugger threads", "shop-worker")
        cmd("package fixture", "OrderService")
        cmd("find class OrderService --package fixture", OWNER)
        cmd("context value string checkout", "checkout")
        cmd("references save cart strong", "cart")
        cmd("references info cart", "cart")
        cmd("references release cart")
        cmd("references list", "<no tracked references>")
        cmd("stack clear")
        cmd("context class " + OWNER, OWNER)
        cmd("class fields", "revenue")
        methods = cmd("class methods static price", DESC)
        require(methods.count("price(") == 2, methods)
        cmd("bytecode " + OWNER + " price " + DESC, "multiplyExact")
        for engine in ("cfr", "procyon"):
            cmd(f"decompile method {OWNER} price {DESC} --engine {engine}", "multiplyExact")
        cmd("dumpclass " + OWNER + ' "order dump.class"')
        require((folder / "order dump.class").read_bytes()[:4] == bytes.fromhex("cafebabe"), "class export")
        report("PASS CLI class discovery, overloaded methods, bytecode, CFR, Procyon and class export")
        (folder / "workflow.jrd").write_text("value flag boolean true\nif @flag goto ok\n"
            "print wrong-path\n:ok\nprint script-ok\nrelease @flag\n", encoding="utf8")
        sp.run(JAVA + ["check", "workflow.jrd"], cwd=folder, check=True, timeout=20, capture_output=True)
        require("wrong-path" not in cmd("script workflow.jrd", "script-ok"), "script branch")
        (folder / "batch.txt").write_text("echo batch-ok\njvmti phase\n", encoding="utf8")
        cmd("batch batch.txt", "batch-ok")
        cmd("tool threads", "Unknown or unavailable tool", allow_error=True)
        before = json.loads(cmd("tool runtime_stats"))["retainedHandles"]
        report("PASS CLI script, batch, live stats")
        cmd("debugger enable")
        point = f"{OWNER} price {DESC} 0"
        cmd("/break " + point)
        cmd("debugger breakpoints", "price")
        target.send("discount 4 250")
        first = stop("price", "breakpoint")
        cmd("/frames 0 10", "settle")
        locals_text = cmd("/locals", "quantity")
        row = re.search(r"(?m)^\[(\d+)\] slot=\d+ .* I quantity = 4$", locals_text)
        require(row, "missing local row index for quantity")
        local = "debugger local-set 0 0 " + row.group(1)
        cmd(local + " int:3", "local updated")
        cmd("/locals", "quantity = 3")
        cmd(local + " int:4", "local updated")
        cmd("/locals", "quantity = 4")
        cmd("debugger locations", "price")
        cmd("debugger current 0 0 3", "price")

        def ticks():
            target.send("state")
            _, line = target.until(r"STATE 1 100 \d+")
            return int(line.split()[-1])

        previous_tick = ticks()
        time.sleep(.1)
        require(ticks() > previous_tick, "scheduler stopped")
        for fmt in ("json", "jsonl"):
            cmd(f'debugger snapshot "live capture.{fmt}" {fmt} 20 0', "exported")
        snap = json.loads((folder / "live capture.json").read_bytes())
        require(snap["target"]["pid"] == target.proc.pid and len(snap["stops"]) == 1, "snapshot identity")
        event = snap["stops"][0]
        require(event["descriptor"] == DESC and event["bci"] == 0 and event["sourceLine"] > 0, event)
        source_line = Path(__file__).with_name("OrderService.java").read_text("utf8").splitlines()[event["sourceLine"] - 1]
        require("multiplyExact" in source_line, source_line)
        require("fixture-local-only" in str(event["locals"]), event["locals"])
        cmd("debugger clear " + point)
        cmd("/step", "stepping")
        second = stop("price", "single_step")
        require(first != second and "bci=0 " not in second, second)
        cmd("/out", "running")
        stop("price(Lfixture/OrderService$Order;)", "step_out")
        cmd("/continue", "running")
        target.until("discount SETTLED 1000")
        report("PASS breakpoint, locals, frames, JSON/JSONL, single step, step-out, resume")
        cmd(f"debugger watch write set {OWNER} revenue I")
        target.send("watch 2 200")
        stop("settle", "field_write")
        cmd("debugger watches clear-all")
        cmd("debugger continue all")
        target.until("watch SETTLED 1400")
        cmd("debugger exception-break java.lang.IllegalArgumentException")
        target.send("invalid 0 100")
        stop("price", "exception")
        cmd("debugger event-breakpoints clear-all")
        cmd("debugger continue all")
        target.until("invalid REJECTED 1400")
        cmd("debugger disable")
        after = json.loads(cmd("tool runtime_stats"))["retainedHandles"]
        require(before == after, f"handle count {before} -> {after}")
        report("PASS field watch, exception, business totals and released handles", after)
        cmd("debugger break " + point)
        target.send("detach 1 50")
        stop("price", "breakpoint")
        shell.send("back")
        shell.finish()
        target.until("detach SETTLED 1450", 6)
        target.send("next 1 50")
        target.until("next SETTLED 1500", 6)
        report("PASS detach while paused and subsequent order")
        return {"events": events, "handlesBefore": before, "handlesAfter": after,
                "revenueAfterDetach": 1500}
    finally:
        if shell.proc.poll() is None:
            try:
                shell.send("debugger continue all\ndebugger disable\nback")
                shell.finish()
            except (OSError, AssertionError, sp.TimeoutExpired):
                pass
        shell.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--only", choices=["cli", "tui", "all"], default="all")
    parser.add_argument("--report", type=Path, help="save projected evidence and test results as JSON")
    args = parser.parse_args()
    if sys.version_info < (3, 11):
        parser.error("Python 3.11+ is required")
    with JAR.open("rb") as handle:
        digest = hashlib.file_digest(handle, "sha256").hexdigest()
    evidence = {"jarSha256": digest,
                "version": VERSION, "platform": platform.system(), "architecture": platform.machine(),
                "java": sp.run(["java", "-version"], capture_output=True, timeout=15,
                               check=True).stderr.decode("utf8", "replace").splitlines()[0]}
    with tempfile.TemporaryDirectory(prefix="jvmrtdp integration ") as temp:
        folder = Path(temp).resolve()
        sp.run(["javac", "-g", "-d", str(folder), str(Path(__file__).with_name("OrderService.java"))],
               timeout=35, check=True)
        with shop(folder) as target:
            if args.only != "tui":
                evidence["cli"] = cli(folder, target)
                evidence["diagnostics"] = diagnostics.check(JAR, folder, VERSION)
            if args.only != "cli":
                from terminal import exercise
                evidence["revenueAfterTui"] = exercise(JAVA, folder, target, 1500 if args.only == "all" else 100)
                evidence["terminal"] = "ConPTY" if os.name == "nt" else "PTY"
        report("PASS clean exit", platform.system())
        if args.report:
            args.report.parent.mkdir(parents=True, exist_ok=True)
            evidence["result"] = "passed"
            args.report.write_text(json.dumps(evidence, indent=2) + "\n", encoding="utf8")


if __name__ == "__main__":
    main()
