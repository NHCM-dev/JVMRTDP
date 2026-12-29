import { execFile } from "node:child_process";

export class ToolError extends Error {}

export class Client {
  #java;
  #jar;
  #inputs = [];
  #timeout;

  constructor(jar, { snapshot, classFile, java = "java", timeout = 30000 } = {}) {
    this.#java = java;
    this.#jar = jar;
    this.#timeout = timeout;
    if (snapshot) this.#inputs.push("--snapshot", snapshot);
    if (classFile) this.#inputs.push("--class-file", classFile);
  }

  #run(command, args, input = "") {
    const argv = ["-jar", this.#jar, command, ...this.#inputs, ...args];
    return new Promise((resolve, reject) => {
      const child = execFile(this.#java, argv, {
        timeout: this.#timeout, windowsHide: true, encoding: "utf8", maxBuffer: 4 * 1024 * 1024
      }, (error, stdout, stderr) => {
        if (error) return reject(new ToolError(stderr.trim() || error.message));
        try {
          resolve(JSON.parse(stdout));
        } catch (cause) {
          reject(new ToolError("Expected UTF-8 JSON from JVMRTDP", { cause }));
        }
      });
      child.stdin.on("error", error => {
        if (error.code !== "EPIPE") reject(new ToolError(error.message));
      });
      child.stdin.end(input);
    });
  }

  tools({ openai = false } = {}) {
    return this.#run("tools", [openai ? "--openai" : "--json"]);
  }

  call(name, args = {}) {
    return this.#run("tool", ["--", name, "-"], JSON.stringify(args));
  }

  async *rows(name, args = {}) {
    for (;;) {
      const page = await this.call(name, args);
      if (!Array.isArray(page.items)) throw new ToolError(name + " is not a paged query");
      yield* page.items;
      if (page.nextOffset === undefined) return;
      args = { ...args, offset: page.nextOffset };
    }
  }

  async ask(question) {
    return (await this.askDetailed(question)).answer;
  }

  askDetailed(question) {
    return this.#run("ask", ["--json", "--", question]);
  }

  mcp() {
    return { command: this.#java, args: ["-jar", this.#jar, "mcp", ...this.#inputs] };
  }
}
