"""Drive an actual terminal. Never choose an existing JVM by list position."""
import os
import queue
import re
import subprocess
import threading
import time

CSI = re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]")


class Terminal:
    def __init__(self, command, folder):
        self.chunks = queue.Queue()
        self.pending = ""
        env = dict(os.environ, TERM="xterm-256color")
        if os.name == "nt":
            from winpty import PtyProcess
            self.proc = PtyProcess.spawn(command, cwd=str(folder), env=env, dimensions=(35, 132))
            self.read = lambda: self.proc.read(8192)
            self.send = self.proc.write
            self.resize = self.proc.setwinsize
        else:
            import pty
            import termios
            self.master, self.slave = pty.openpty()
            self.resize = lambda rows, cols: termios.tcsetwinsize(self.slave, (rows, cols))
            self.resize(35, 132)
            self.proc = subprocess.Popen(command, cwd=folder, env=env, stdin=self.slave,
                                         stdout=self.slave, stderr=self.slave)
            self.read = lambda: os.read(self.master, 8192).decode("utf8", "replace")
            self.send = lambda text: os.write(self.master, text.encode())
        threading.Thread(target=self.pump, daemon=True).start()

    def pump(self):
        try:
            while True:
                chunk = self.read()
                if not chunk:
                    break
                self.chunks.put(chunk)
        except (OSError, EOFError):
            pass
        finally:
            self.chunks.put(None)

    def expect(self, token, timeout=18, diagnostic=False):
        end = time.monotonic() + timeout
        while True:
            text = CSI.sub("", self.pending)
            if token in text:
                self.pending = text.split(token, 1)[1]
                return
            try:
                part = self.chunks.get(timeout=max(0, end - time.monotonic()))
            except queue.Empty:
                part = None
            if part is None:
                # The selector may list unrelated local JVMs. Never log its contents.
                raise AssertionError(f"TUI missing {token!r}" + (f" in {text.strip()[-650:]!r}" if diagnostic else ""))
            self.pending += part

    def finish(self):
        if os.name == "nt":
            end = time.monotonic() + 10
            while self.proc.isalive() and time.monotonic() < end:
                time.sleep(.1)
            if self.proc.isalive() or self.proc.exitstatus != 0:
                raise AssertionError("ConPTY controller did not exit normally")
        elif self.proc.wait(10) != 0:
            raise AssertionError("PTY controller did not exit normally")

    def close(self):
        if os.name == "nt":
            self.proc.close(force=True)
        else:
            if self.proc.poll() is None:
                self.proc.kill()
            self.proc.wait(10)
            os.close(self.slave)
            os.close(self.master)


def controller(java, folder):
    tty = Terminal(java + ["--cli"], folder)
    try:
        tty.expect("jvmrtdp>")
        tty.send("exit\x03")
        tty.expect("jvmrtdp>")
        tty.send("help ps\r")
        tty.expect("The first column", diagnostic=True)
        tty.expect("jvmrtdp>")
        tty.send("ver\r")
        tty.expect("JVMRTDP ", diagnostic=True)
        tty.expect("jvmrtdp>")
        tty.send("history clear\r")
        tty.expect("jvmrtdp>")
        tty.send("\x04")
        tty.finish()
        print("PASS controller prompt, help, alias, Ctrl+C, history clear and Ctrl+D", flush=True)
    finally:
        tty.close()


def exercise(java, folder, target, starting_revenue):
    controller(java, folder)
    pid = str(target.proc.pid)
    tty = Terminal(java + ["--tui"], folder)
    send = tty.send
    try:
        tty.expect("Local JVMs")
        send("/" + pid)
        tty.expect("fixture.OrderService", 30)
        send("\x15fixture.OrderService")
        tty.expect("fixture.OrderService_")
        send("\x1b")
        time.sleep(.3)
        send("p" + pid)
        tty.expect("PID " + pid + "_")
        send("\r")
        tty.expect("JVMRTDP " + pid, 35)
        tty.expect("Ctrl+P Views")
        print("PASS TUI selector, filter and direct PID attach", flush=True)
        send("?")
        tty.expect("Keys / browse", diagnostic=True)
        send("Global")
        tty.expect("Global_", diagnostic=True)
        send("?")
        tty.expect("Ctrl+P Views", diagnostic=True)
        send("\x10threads")
        tty.expect("threads_", diagnostic=True)
        send("\r")
        tty.expect("shop-worker", diagnostic=True)
        tty.resize(23, 76)
        tty.expect("| threads |", diagnostic=True)
        tty.resize(35, 132)
        tty.expect("| CTX", diagnostic=True)
        print("PASS TUI keyboard help, view search, live threads and resize", flush=True)
        send("\x0b")
        tty.expect("Command  /  session", diagnostic=True)
        send("exit\x03")
        send('var cart = "orders"\r')
        tty.expect("cart ==> ", diagnostic=True)
        send("cart.length()\r")
        tty.expect("==> 6", diagnostic=True)
        send("cart.len\t\r")
        tty.expect("==> 6", diagnostic=True)
        send("cart.subsring(2)\x1b[D\x1b[D\x1b[D\x1b[D\x1b[D\x1b[D\x1b[Dt\r")
        tty.expect("==> ders", diagnostic=True)
        send("\x0b")
        tty.expect("Ctrl+P Views", diagnostic=True)
        print("PASS TUI command drawer, method call and inline edit", flush=True)
        send("\x1bOQ")
        prompt = "target[" + pid
        tty.expect(prompt, diagnostic=True)
        send("ping\r")
        tty.expect("pong", diagnostic=True)
        tty.expect(prompt, diagnostic=True)
        send("\x1b[A\r")
        tty.expect("pong", diagnostic=True)
        tty.expect(prompt, diagnostic=True)
        send("pinXg\x1b[D\x7f\r")
        tty.expect("pong", diagnostic=True)
        tty.expect(prompt, diagnostic=True)
        send("exit\x03")
        tty.expect(prompt, diagnostic=True)
        send("clear\r")
        tty.expect(prompt, diagnostic=True)
        send("pin\t\r")
        tty.expect("pong", diagnostic=True)
        tty.expect(prompt, diagnostic=True)
        send("cart.len\t\r")
        tty.expect("==> 6", diagnostic=True)
        tty.expect(prompt, diagnostic=True)
        send("/vars\r")
        tty.expect("cart ==> ", diagnostic=True)
        send("/drop cart\r")
        tty.expect("Released cart", diagnostic=True)
        send("history\r")
        tty.expect("/drop cart", diagnostic=True)
        print("PASS CLI arrows, history, Ctrl+C, clear, completion and shared variables", flush=True)
        send("context class fixture.OrderService\r")
        tty.expect("context = class fixture.OrderService", diagnostic=True)
        send("debugger break fixture.OrderService price (IILjava/lang/String;)I 0\r")
        tty.expect("ok", diagnostic=True)
        send("tui\r")
        tty.expect("CTX class fixture.OrderService", diagnostic=True)
        send("\x10debug\r")
        tty.expect("Target is running", diagnostic=True)
        target.send("screen 3 100")
        tty.expect("breakpoint at fixture.OrderService.price", diagnostic=True)
        send("\x1b[18~")
        tty.expect("single_step", diagnostic=True)
        send("\x1b[19~")
        target.until(f"screen SETTLED {starting_revenue + 270}", 12)
        tty.expect("Target is running", diagnostic=True)
        print("PASS TUI F2, CLI context, breakpoint, F7 step and F8 resume", flush=True)
        send("q")
        tty.expect("Local JVMs")
        send("q")
        tty.finish()
        target.send("post-screen 1 10")
        target.until(f"post-screen SETTLED {starting_revenue + 280}", 8)
        print("PASS TUI detach, subsequent order and exit", flush=True)
        return starting_revenue + 280
    finally:
        tty.close()
