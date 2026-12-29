export class ToolError extends Error {}
export interface Options {
  snapshot?: string;
  classFile?: string;
  java?: string;
  /** Milliseconds per JVM invocation. */
  timeout?: number;
}
type PageArgs = { filter?: string; offset?: number; limit?: number };
type PagedTool = "threads" | "stops" | "frames" | "methods";
type Query<T extends PagedTool> = T extends "frames" ? [args: PageArgs & {stop: number}] : [args?: PageArgs];
type Row = Record<string, string | number | boolean>;
export class Client {
  constructor(jar: string, options?: Options);
  tools(options?: {openai?: boolean}): Promise<object[]>;
  call(name: "describe_type", args: {descriptor: string}): Promise<{type: string} | {parameters: string[]; returns: string}>;
  call(name: "check_script", args: {source: string}): Promise<{valid: true; instructions: number}>;
  call(name: "build_info"): Promise<{name: string; version: string}>;
  call(name: "class_summary"): Promise<{class: string; majorVersion: number; methods: number}>;
  call(name: "snapshot_summary"): Promise<{capturedAt: string; threads: number; stops: number; states: Record<string, number>}>;
  call<T extends PagedTool>(name: T, ...args: Query<T>): Promise<{items: Row[]; total: number; offset: number; nextOffset?: number}>;
  rows<T extends PagedTool>(name: T, ...args: Query<T>): AsyncGenerator<Row>;
  call(name: "stop_details", args: {stop: number}): Promise<{capturedAt: string; stop: Row; frames: {items: Row[]; total: number; offset: number; nextOffset?: number}}>;
  ask(question: string): Promise<string>;
  askDetailed(question: string): Promise<{answer: string; rounds: number; calls: {name: string; success: boolean; cached: boolean}[]}>;
  mcp(): {command: string; args: string[]};
}
