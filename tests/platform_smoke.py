"""Verify only the disposable JVM started by this script. Run with a full JDK 17+."""
import argparse
import json
import os
import platform
import zipfile
from pathlib import Path
import subprocess
import tempfile
from threading import Timer

ROOT = Path(__file__).resolve().parents[1]
FIXTURE = """public final class LocalDiagnosticFixture {
    public static void main(String[] args) throws Exception {
        System.out.println("READY");
        System.in.read();
    }
}
"""


def check(jar, library, no_perf=False):
    with tempfile.TemporaryDirectory(prefix="jvmrtdp test ") as folder:
        directory = Path(folder)
        source = directory / "LocalDiagnosticFixture.java"
        source.write_text(FIXTURE, encoding="utf8")
        subprocess.run(["javac", str(source)], check=True, timeout=30)
        command = ["java", "-Djava.net.preferIPv6Addresses=true", "-XX:+EnableDynamicAgentLoading", "--enable-native-access=ALL-UNNAMED"]
        if no_perf:
            command.append("-XX:-UsePerfData")
        if library:
            command.append("-agentpath:" + str(library))
        command += ["-cp", folder, "LocalDiagnosticFixture"]
        with subprocess.Popen(command, cwd=folder, stdin=subprocess.PIPE,
                              stdout=subprocess.PIPE, stderr=subprocess.PIPE) as target:
            try:
                startup = Timer(20, target.kill)
                startup.start()
                try:
                    assert target.stdout.readline().strip() == b"READY", "fixture startup failed"
                finally:
                    startup.cancel()
                cli = ["java", "-jar", str(jar)]
                listing = subprocess.run(cli + ["ps"], capture_output=True, timeout=20, check=True)
                matches = [line for line in listing.stdout.splitlines()
                           if line.strip() and line.split()[0] == str(target.pid).encode()]
                assert len(matches) == 1, "fixture missing or listed twice"
                if not no_perf:
                    assert b"LocalDiagnosticFixture" in matches[0], "provider entry lost"
                for attempt in range(2):
                    result = subprocess.run(cli + ["attach", str(target.pid)], capture_output=True,
                                            input=(b"native\nping\njvmti phase\ncontext class LocalDiagnosticFixture\n"
                                                   b"class methods static main\n"
                                                   b'bytecode LocalDiagnosticFixture main "([Ljava/lang/String;)V"\n'
                                                   b"jvmti capabilities\ntool runtime_stats\nback\n"), timeout=35)
                    output = result.stdout.decode("utf8", errors="replace")
                    error = result.stderr.decode("utf8", errors="replace")
                    if error:
                        print(error, flush=True)
                    print("Connection", attempt + 1, output.splitlines()[:3], flush=True)
                    assert result.returncode == 0 and "JVMTI=0x" in output and "LIVE" in output.upper()
                    assert "jvmrtdp-agent/" + (ROOT / "VERSION").read_text().strip() + "," in output, output
                    assert "PONG" in output.upper(), output
                    assert "LocalDiagnosticFixture.main(java.lang.String[])" in output, output
                    assert "invokevirtual" in output and '"READY"' in output, output
                    if library:
                        assert "can_generate_breakpoint_events" in output.lower(), output
                    stats = next(json.loads(line) for line in output.splitlines() if line.startswith("{"))
                    assert stats["liveThreads"] > 0 and stats["loadedClasses"] > 0
            finally:
                try:
                    out, err = target.communicate(input=b"\n", timeout=10)
                except subprocess.TimeoutExpired:
                    target.kill()
                    out, err = target.communicate()
                    raise
                finally:
                    print((out + err).decode("utf8", errors="replace"), flush=True)
            assert target.returncode == 0, "fixture did not exit cleanly"
    print("PASS", os.name, "preloaded" if library else "dynamic")


def check_packaged_library(jar):
    system, filename = {
        "Darwin": ("macos", "libjvmrtdp-agent.dylib"),
        "Linux": ("linux", "libjvmrtdp-agent.so"),
        "Windows": ("windows", "jvmrtdp-agent.dll"),
    }[platform.system()]
    arch = platform.machine().lower()
    arch = {"amd64": "x86_64", "arm64": "aarch64"}.get(arch, arch)
    entry = f"natives/{system}-{arch}/{filename}"
    with tempfile.TemporaryDirectory(prefix="jvmrtdp library ") as folder:
        with zipfile.ZipFile(jar) as archive:
            library = Path(archive.extract(entry, folder)).resolve()
        if system == "macos":
            original = ROOT / "build/native-install" / entry
            assert original.read_bytes() == library.read_bytes(), "packaging changed the signed dylib"
            for path in (original, library):
                subprocess.run(["codesign", "--verify", "--strict", "--verbose=2", str(path)], check=True)
        check(jar, library)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--jar", type=Path, default=ROOT / "build/libs" / f"JVMRTDP-{(ROOT / 'VERSION').read_text().strip()}.jar")
    preload = parser.add_mutually_exclusive_group()
    preload.add_argument("--no-perf", action="store_true", help="disable performance counters in the fixture")
    preload.add_argument("--preload", type=Path)
    preload.add_argument("--preload-jar", action="store_true",
                         help="test the host library inside the JAR and verify macOS signatures")
    args = parser.parse_args()
    if args.preload_jar:
        check_packaged_library(args.jar.resolve())
    else:
        check(args.jar.resolve(), args.preload.resolve() if args.preload else None, args.no_perf)
