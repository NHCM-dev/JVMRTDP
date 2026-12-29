"""Exercise the packaged CLI, SDKs, MCP and model loop using only synthetic data."""
import json
import os
from pathlib import Path
import subprocess
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer
from threading import Thread

from python.jvmrtdp import Client, ToolError

root = Path(__file__).resolve().parents[1]
jar = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else root / "build/libs" / f"JVMRTDP-{(root / 'VERSION').read_text().strip()}.jar"
snapshot = root / "examples/diagnostics.json"
client = Client(jar, snapshot=snapshot)
assert client.call("check_script", source="goto done\n:done")["instructions"] == 1
assert len(client.tools()) == 8
assert client.tools(openai=True)[0]["type"] == "function"
assert [row["name"] for row in client.rows("threads", limit=1)] == ["main", "worker-1"]
assert client.call("frames", stop=0)["items"][0]["method"] == "poll"
try:
    client.call("threads", limit=100)
except ToolError as exc:
    assert "limit" in str(exc)
else:
    raise AssertionError("Expected a limit error")

config = client.mcp()
messages = [
    {"id": 1, "method": "initialize", "params": {"protocolVersion": "2025-11-25", "capabilities": {},
                                                  "clientInfo": {"name": "smoke", "version": "1"}}},
    {"method": "notifications/initialized"},
    {"id": 2, "method": "tools/list"},
    {"id": 4, "method": "resources/list"},
    {"id": 5, "method": "resources/read", "params": {"uri": "jvmrtdp://diagnostics/snapshot"}},
    {"id": 6, "method": "prompts/list"},
    {"id": 7, "method": "prompts/get", "params": {"name": "triage_snapshot"}},
    {"id": 3, "method": "tools/call", "params": {"name": "threads", "arguments": {"filter": "worker"}}},
]
requests = "".join(json.dumps({"jsonrpc": "2.0", **msg}) + "\n" for msg in messages)
response = subprocess.run([config["command"], *config["args"]], input=requests.encode(),
                          capture_output=True, timeout=30, check=True)
results = [json.loads(line) for line in response.stdout.splitlines()]
assert [msg["id"] for msg in results] == [1, 2, 4, 5, 6, 7, 3]
assert len(results[2]["result"]["resources"]) == 2
assert json.loads(results[3]["result"]["contents"][0]["text"])["threads"] == 2
assert len(results[4]["result"]["prompts"]) == 2
assert "stop_details" in results[5]["result"]["messages"][0]["content"]["text"]
assert results[-1]["result"]["structuredContent"]["total"] == 1


class Model(BaseHTTPRequestHandler):
    def do_POST(self):
        assert self.path == "/v1/chat/completions"
        assert self.headers["Authorization"] == "Bearer smoke-test"
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        assert body["model"] == "mock"
        assert len(body["tools"]) == 8
        messages = body["messages"]
        if messages[-1]["role"] == "user":
            assert "worker-1" not in str(body)
            msg = {"role": "assistant", "tool_calls": [{"id": "a", "type": "function",
                   "function": {"name": "snapshot_summary", "arguments": "{}"}}]}
        else:
            assert messages[-1]["tool_call_id"] == "a"
            assert json.loads(messages[-1]["content"])["threads"] == 2
            msg = {"role": "assistant", "content": "共 2 个线程"}
        data = json.dumps({"choices": [{"message": msg}]}).encode()
        self.send_response(200)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


with HTTPServer(("127.0.0.1", 0), Model) as server:
    os.environ.update(JVMRTDP_LLM_URL=f"http://127.0.0.1:{server.server_port}/v1/chat/completions",
                      JVMRTDP_LLM_MODEL="mock", JVMRTDP_LLM_KEY="smoke-test")
    worker = Thread(target=server.serve_forever, daemon=True)
    worker.start()
    try:
        assert client.ask_detailed("有多少线程？")["calls"] == [
            {"name": "snapshot_summary", "success": True, "cached": False}]
        assert client.ask("有多少线程？") == "共 2 个线程"
        subprocess.run(["node", str(root / "sdk/node/smoke.mjs"), str(jar), str(snapshot)],
                       timeout=90, check=True)
    finally:
        server.shutdown()
        worker.join()
print("Python, Node, MCP and Chat Completions passed")
