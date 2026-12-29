"""JVMRTDP CLI client. Python 3.9+, standard library only."""
import json
import subprocess
from typing import Any, Iterator


class ToolError(RuntimeError):
    """A JVMRTDP invocation failed."""


class Client:
    def __init__(self, jar, *, snapshot=None, class_file=None, java="java", timeout=30):
        self._command = [str(java), "-jar", str(jar)]
        self._inputs = []
        for option, path in (("--snapshot", snapshot), ("--class-file", class_file)):
            if path is not None:
                self._inputs.extend((option, str(path)))
        self.timeout = timeout

    def _run(self, command, *args, data=None):
        payload = b"" if data is None else json.dumps(data, allow_nan=False).encode()
        try:
            result = subprocess.run([*self._command, command, *self._inputs, *args],
                                    input=payload, capture_output=True, timeout=self.timeout)
        except (OSError, subprocess.TimeoutExpired) as error:
            raise ToolError(str(error)) from error
        if result.returncode:
            raise ToolError(result.stderr.decode("utf-8", errors="replace").strip()
                            or f"Exit code {result.returncode}")
        try:
            return json.loads(result.stdout)
        except (ValueError, UnicodeError) as error:
            raise ToolError("Expected UTF-8 JSON from JVMRTDP") from error

    def tools(self, *, openai=False) -> list:
        return self._run("tools", "--openai" if openai else "--json")

    def call(self, name: str, **arguments: Any) -> dict:
        return self._run("tool", "--", name, "-", data=arguments)

    def rows(self, name: str, **arguments: Any) -> Iterator[dict]:
        while True:
            page = self.call(name, **arguments)
            if "items" not in page:
                raise ToolError(f"{name} is not a paged query")
            yield from page["items"]
            if "nextOffset" not in page:
                return
            arguments["offset"] = page["nextOffset"]

    def ask(self, question: str) -> str:
        return self.ask_detailed(question)["answer"]

    def ask_detailed(self, question: str) -> dict:
        return self._run("ask", "--json", "--", question)

    def mcp(self) -> dict:
        return {"command": self._command[0], "args": [*self._command[1:], "mcp", *self._inputs]}
