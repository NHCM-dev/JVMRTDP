"""Exercise the packaged MCP server, model adapter and SDK with fresh debugger exports."""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer
import os
import subprocess
import threading
from unittest.mock import patch

from jvmrtdp import Client, ToolError


def verify(condition, details):
    if not condition:
        raise AssertionError(details)


def check(jar, folder, version):
    snapshot = folder / "live capture.json"
    source = json.loads(snapshot.read_bytes())
    original = source["stops"][0]
    client = Client(jar, snapshot=snapshot, class_file=folder / "order dump.class")
    metadata = client.call("stop_details", stop=0)
    frames = list(client.rows("frames", stop=0, limit=3))
    verify(len(frames) == len(original["frames"]) and len(frames) >= 4, frames)
    verify([row["method"] for row in frames[:3]] == ["price", "price", "settle"], frames)
    verify(metadata["frames"]["items"] == frames[:5], metadata)
    verify(metadata["stop"]["thread"] == original["thread"] and "shop-worker" in original["thread"], metadata)
    verify(metadata["stop"]["descriptor"] == original["descriptor"], metadata)
    verify("locals" not in str(metadata) and "fixture-local-only" not in str(metadata), "local value escaped")
    methods = list(client.rows("methods", filter="price", limit=1))
    verify(len(methods) == 2 and original["descriptor"] in [m["descriptor"] for m in methods], methods)
    verify(client.call("describe_type", descriptor=original["descriptor"])["returns"] == "int", "descriptor")
    lines = Client(jar, snapshot=folder / "live capture.jsonl")
    other = lines.call("stop_details", stop=0)
    verify(other["stop"] == metadata["stop"] and other["frames"] == metadata["frames"], other)
    try:
        client.call("frames", stop=99999)
    except ToolError as error:
        verify("Unknown stop index" in str(error), error)
    else:
        raise AssertionError("Invalid stop was accepted")
    print("PASS Python SDK, real JSON/JSONL agreement and dumped class metadata", flush=True)

    config = client.mcp()
    requests = []

    def rpc(method, **params):
        msg = dict(jsonrpc="2.0", method=method, params=params)
        if not method.startswith("notifications/"):
            msg["id"] = len(requests)
        requests.append(msg)
        return msg.get("id")

    init = rpc("initialize", protocolVersion="2025-11-25", capabilities={},
               clientInfo={"name": "shop-test", "version": "1"})
    rpc("notifications/initialized")
    catalog = rpc("tools/list")
    resources = rpc("resources/list")
    resource = rpc("resources/read", uri="jvmrtdp://diagnostics/snapshot")
    prompt = rpc("prompts/get", name="triage_snapshot")
    build = rpc("tools/call", name="build_info")
    signature = rpc("tools/call", name="describe_type", arguments={"descriptor": original["descriptor"]})
    script = rpc("tools/call", name="check_script", arguments={"source": (folder / "workflow.jrd").read_text("utf8")})
    summary = rpc("tools/call", name="snapshot_summary")
    stops = rpc("tools/call", name="stops", arguments={"filter": "shop-worker"})
    stack = rpc("tools/call", name="frames", arguments={"stop": 0, "limit": 3})
    owner = rpc("tools/call", name="class_summary")
    threads = rpc("tools/call", name="threads", arguments={"filter": "shop-worker"})
    details = rpc("tools/call", name="stop_details", arguments={"stop": 0})
    method = rpc("tools/call", name="methods", arguments={"filter": "price"})
    invalid = rpc("tools/call", name="frames", arguments={"stop": 99999})
    path = rpc("tools/call", name="threads", arguments={"path": "invalid"})
    unavailable = rpc("tools/call", name="runtime_stats")
    ping = rpc("ping")
    payload = "".join(json.dumps(request) + "\n" for request in requests)
    result = subprocess.run([config["command"], *config["args"]], input=payload.encode(),
                            capture_output=True, check=True, timeout=30)
    verify(b"fixture-local-only" not in result.stdout, "MCP exposed a local")
    replies = [json.loads(line) for line in result.stdout.splitlines()]
    verify([r["id"] for r in replies] == [q["id"] for q in requests if "id" in q], "MCP response IDs")
    by_id = {r["id"]: r for r in replies}
    data = {i: r["result"] for i, r in by_id.items() if "result" in r}
    verify(data[init]["protocolVersion"] == "2025-11-25", "protocol")
    verify(len(data[catalog]["tools"]) == 10 and len(data[resources]["resources"]) == 3, "catalog")
    verify(json.loads(data[resource]["contents"][0]["text"])["threads"] == len(source["threads"]), "thread count")
    verify("stop_details" in data[prompt]["messages"][0]["content"]["text"], "prompt")
    verify(data[build]["structuredContent"]["version"] == version, "build")
    verify(data[signature]["structuredContent"]["returns"] == "int", "return type")
    verify(data[script]["structuredContent"]["valid"], "script")
    verify(data[summary]["structuredContent"]["stops"] == 1, "stop count")
    verify(data[stops]["structuredContent"]["items"] == [metadata["stop"]], "worker stop")
    verify(data[stack]["structuredContent"]["items"] == frames[:3], "stack")
    verify(data[owner]["structuredContent"]["class"] == "fixture.OrderService", "binary name")
    worker = data[threads]["structuredContent"]["items"]
    verify(len(worker) == 1 and worker[0]["debuggerPaused"], worker)
    verify(data[details]["structuredContent"] == json.loads(data[details]["content"][0]["text"]) == metadata,
           "MCP and SDK disagree")
    verify(data[method]["structuredContent"]["items"] == methods, "overloads")
    verify(data[invalid]["isError"] and data[path]["isError"], "tool error")
    verify(by_id[unavailable]["error"]["code"] == -32602 and data[ping] == {}, "session recovery")
    print("PASS MCP discovery, 10 tools, prompts, resources, worker pause, overloads, errors, recovery", flush=True)
    return {"toolNames": [t["name"] for t in data[catalog]["tools"]], "thread": worker[0],
            "stopDetails": metadata, "overloads": methods, "modelStub": model(client, metadata)}


def model(client, expected):
    # The local responder chooses the second query using the first real tool result.
    class Model(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            verify("fixture-local-only" not in str(body), "model received a private local")
            last = body["messages"][-1]
            if last["role"] == "user":
                name, args = "stops", {"filter": "shop-worker"}
            elif last["tool_call_id"] == "stops":
                matches = json.loads(last["content"])["items"]
                name, args = "stop_details", {"stop": matches[0]["index"]}
            else:
                event = json.loads(last["content"])
                verify(event == expected, "model evidence")
                name = None
                stop = event["stop"]
                answer = f'{stop["method"]} at BCI {stop["bci"]}, line {stop["sourceLine"]}'
            message = {"role": "assistant"}
            if name:
                message["tool_calls"] = [{"type": "function", "id": name,
                    "function": {"name": name, "arguments": json.dumps(args)}}]
            else:
                message["content"] = answer
            output = json.dumps({"choices": [{"message": message}]}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(output)))
            self.end_headers()
            self.wfile.write(output)

    with HTTPServer(("127.0.0.1", 0), Model) as server:
        worker = threading.Thread(target=server.serve_forever, daemon=True)
        worker.start()
        try:
            with patch.dict(os.environ, JVMRTDP_LLM_MODEL="fixture", JVMRTDP_LLM_KEY="",
                            JVMRTDP_LLM_URL=f"http://127.0.0.1:{server.server_port}/v1/chat/completions"):
                answer = client.ask_detailed("Where did shop-worker pause?")
            verify(answer["answer"] == f'price at BCI 0, line {expected["stop"]["sourceLine"]}', answer)
            verify([x["name"] for x in answer["calls"]] == ["stops", "stop_details"], answer)
            print("PASS local model transport", answer, flush=True)
            return answer
        finally:
            server.shutdown()
            worker.join()
