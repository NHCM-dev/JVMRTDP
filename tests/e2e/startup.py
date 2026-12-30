"""Verify bootstrap pauses and event filters using our own disposable JVM."""
from pathlib import Path
import os
import platform
from unittest.mock import patch
import subprocess
import tempfile
import time
from run import Lines, JAVA, ROOT, native, require

with tempfile.TemporaryDirectory(prefix="startup fixture ") as temp:
    folder = Path(temp).resolve()
    lib = native(folder)
    subprocess.run(["javac", "-g", "-d", str(folder), str(ROOT / "examples/StartupDemo.java")],
                   check=True, timeout=30)
    for option, locations in [
            ("break-clinit=StartupDemo,break-main=StartupDemo", ["class_init at StartupDemo.<clinit>", "main_entry at StartupDemo.main"]),
            ("breakclinit=StartupDemo", ["class_init at StartupDemo.<clinit>"]),
            ("break-main=StartupDemo", ["main_entry at StartupDemo.main"]),
            ("break-entry=StartupDemo#price#()I,break-exit=StartupDemo#price#()I",
             ["method_entry at StartupDemo.price", "method_exit at StartupDemo.price"]),
            ("break-exception=StartupDemoFailure", ["exception at StartupDemo.main"])]:
        key = {"Windows": "PATH", "Darwin": "DYLD_LIBRARY_PATH"}.get(platform.system(), "LD_LIBRARY_PATH")
        path = str(Path(lib).parent) + os.pathsep + os.environ.get(key, "")
        mode = "-agentlib:jvmrtdp-agent" if option.startswith("break-main=") else "-agentpath:" + lib
        extra = ["--exception"] if option.startswith("break-exception=") else []
        with patch.dict(os.environ, {key: path}):
            target = Lines(["java", "-XX:+EnableDynamicAgentLoading", "--enable-native-access=ALL-UNNAMED",
                            mode + "=" + option, "-cp", str(folder), "StartupDemo", *extra], folder)
        shell = None
        try:
            time.sleep(.8)
            require(target.proc.poll() is None, "StartupDemo exited without a stop")
            shell = Lines(JAVA + ["attach", str(target.proc.pid)], folder)
            for location in locations:
                deadline = time.monotonic() + 30
                while True:
                    shell.send("/where\necho END")
                    text, _ = shell.until("END")
                    if location in text:
                        print("PASS", mode.split(":")[0], option, next(s for s in text.splitlines() if location in s), flush=True)
                        break
                    require(time.monotonic() < deadline, text)
                    time.sleep(.1)
                shell.send("/continue all")
            target.until("READY 25", 10)
            target.finish()
        finally:
            if shell:
                shell.close()
            target.close()
