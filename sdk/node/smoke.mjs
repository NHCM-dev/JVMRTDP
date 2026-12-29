import assert from "node:assert/strict";
import { Client, ToolError } from "./jvmrtdp.mjs";

const [, , jar, snapshot] = process.argv;
const client = new Client(jar, { snapshot });
assert.equal((await client.tools()).length, 8);
assert.equal((await client.tools({ openai: true }))[0].type, "function");
assert.equal((await client.call("describe_type", { descriptor: "(I)Z" })).returns, "boolean");
assert.equal((await client.call("stop_details", {stop: 0})).stop.thread, "worker-1");
assert.ok(client.mcp().args.includes("mcp"));
const names = [];
for await (const row of client.rows("threads", { limit: 1 })) names.push(row.name);
assert.deepEqual(names, ["main", "worker-1"]);
await assert.rejects(client.call("threads", { limit: 0 }), ToolError);
assert.equal((await client.askDetailed("有多少线程？")).calls[0].name, "snapshot_summary");
assert.equal(await client.ask("有多少线程？"), "共 2 个线程");
