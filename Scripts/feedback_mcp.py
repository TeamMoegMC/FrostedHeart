"""Command-line client for the playtest feedback MCP server (Streamable HTTP).

Use this when a Claude Code session cannot mount the server as an MCP connector: it speaks the
same JSON-RPC protocol (initialize -> notifications/initialized -> tools/list / tools/call).

Configuration (first match wins):
    env FEEDBACK_MCP_URL / FEEDBACK_MCP_TOKEN
    .claude/feedback-mcp.local.json in the repo root: {"url": "http://host:port/mcp", "token": "mcp_..."}
.claude/ is gitignored, so the token stays out of commits.

Usage:
    python3 Scripts/feedback_mcp.py tickets [filters]        list tickets (k_mm_ticket_list)
    python3 Scripts/feedback_mcp.py ticket <T-...>           read one ticket in full (k_mm_ticket_get)
    python3 Scripts/feedback_mcp.py tools [-v] [filter]      list tools (-v: show input schemas)
    python3 Scripts/feedback_mcp.py schema <tool>            print one tool's description and input schema
    python3 Scripts/feedback_mcp.py call <tool> [args...]    call a tool
    python3 Scripts/feedback_mcp.py task <task_id>           fetch the result of an async task
    python3 Scripts/feedback_mcp.py cancel <task_id>         cancel an async task
    python3 Scripts/feedback_mcp.py download <file_id> [out] download a file from /media

Tool arguments are either a single JSON object or key=value pairs. key=value always sends a string
(this server declares every parameter as a string); key:=value sends raw JSON. @path reads a JSON
object from a file, @- from stdin (handy for long ticket bodies).

    python3 Scripts/feedback_mcp.py tickets --status 待创建 --keyword 仓库
    python3 Scripts/feedback_mcp.py call k_mm_ticket_update ticket_id=T-... status=处理中 author=wyc
    python3 Scripts/feedback_mcp.py call k_mm_ticket_write '{"ticket_id": "T-...", "mode": "append", "content": "..."}'

Tool calls that run longer than 20 s come back as a task_id; `call` then polls the task-result
tool until it finishes (--no-wait prints the task_id and returns). --raw prints the full JSON-RPC
result instead of only the text content.
"""

import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CONFIG_PATH = os.path.join(REPO_ROOT, ".claude", "feedback-mcp.local.json")
PROTOCOL_VERSION = "2025-06-18"
TASK_RESULT_TOOL = "k_mm_mcp_task_result"
TASK_CANCEL_TOOL = "k_mm_mcp_task_cancel"


def load_config():
    url = os.environ.get("FEEDBACK_MCP_URL")
    token = os.environ.get("FEEDBACK_MCP_TOKEN")
    if (not url or not token) and os.path.exists(CONFIG_PATH):
        with open(CONFIG_PATH, encoding="utf-8") as f:
            cfg = json.load(f)
        url = url or cfg.get("url")
        token = token or cfg.get("token")
    if not url or not token:
        sys.exit("feedback_mcp: set FEEDBACK_MCP_URL and FEEDBACK_MCP_TOKEN, or write " + CONFIG_PATH)
    if not urllib.parse.urlparse(url).path.strip("/"):
        url = url.rstrip("/") + "/mcp"
    return url, token


class McpError(Exception):
    pass


class McpClient:
    def __init__(self, url, token, timeout=60):
        self.url = url
        self.token = token
        self.timeout = timeout
        self.session_id = None
        self.next_id = 1

    def _post(self, payload, expect_response=True):
        headers = {
            "Authorization": "Bearer " + self.token,
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream",
            "MCP-Protocol-Version": PROTOCOL_VERSION,
        }
        if self.session_id:
            headers["Mcp-Session-Id"] = self.session_id
        req = urllib.request.Request(self.url, data=json.dumps(payload).encode("utf-8"),
                                     headers=headers, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                sid = resp.headers.get("Mcp-Session-Id")
                if sid:
                    self.session_id = sid
                body = resp.read().decode("utf-8")
                ctype = resp.headers.get("Content-Type", "")
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "replace")
            raise McpError("HTTP %d from %s: %s" % (e.code, self.url, detail or e.reason))
        except urllib.error.URLError as e:
            raise McpError("cannot reach %s: %s" % (self.url, e.reason))
        if not expect_response:
            return None
        if "text/event-stream" in ctype:
            return self._from_sse(body, payload.get("id"))
        if not body.strip():
            raise McpError("empty response to " + payload.get("method", "?"))
        return json.loads(body)

    @staticmethod
    def _from_sse(body, want_id):
        # Pick the JSON-RPC message answering our request out of the event stream.
        for event in re.split(r"\r?\n\r?\n", body):
            data = "\n".join(line[5:].lstrip() for line in event.splitlines() if line.startswith("data:"))
            if not data:
                continue
            msg = json.loads(data)
            if msg.get("id") == want_id and ("result" in msg or "error" in msg):
                return msg
        raise McpError("no response for request %s in event stream" % want_id)

    def request(self, method, params=None):
        payload = {"jsonrpc": "2.0", "id": self.next_id, "method": method}
        self.next_id += 1
        if params is not None:
            payload["params"] = params
        msg = self._post(payload)
        if "error" in msg:
            err = msg["error"]
            raise McpError("%s failed: %s %s" % (method, err.get("code"), err.get("message")))
        return msg.get("result")

    def notify(self, method, params=None):
        payload = {"jsonrpc": "2.0", "method": method}
        if params is not None:
            payload["params"] = params
        self._post(payload, expect_response=False)

    def connect(self):
        result = self.request("initialize", {
            "protocolVersion": PROTOCOL_VERSION,
            "capabilities": {},
            "clientInfo": {"name": "frostedheart-feedback-cli", "version": "1.0"},
        })
        self.notify("notifications/initialized")
        return result

    def list_tools(self):
        tools, cursor = [], None
        while True:
            result = self.request("tools/list", {"cursor": cursor} if cursor else {})
            tools.extend(result.get("tools", []))
            cursor = result.get("nextCursor")
            if not cursor:
                return tools

    def call_tool(self, name, arguments):
        return self.request("tools/call", {"name": name, "arguments": arguments})


def parse_tool_args(items):
    if not items:
        return {}
    if len(items) == 1 and items[0].startswith("@"):
        src = items[0][1:]
        text = sys.stdin.read() if src == "-" else open(src, encoding="utf-8").read()
        return json.loads(text)
    if len(items) == 1 and items[0].lstrip().startswith("{"):
        return json.loads(items[0])
    args = {}
    for item in items:
        if "=" not in item:
            sys.exit("feedback_mcp: argument %r is not key=value or a JSON object" % item)
        key, value = item.split("=", 1)
        if key.endswith(":"):
            args[key[:-1]] = json.loads(value)
        else:
            args[key] = value
    return args


def result_text(result):
    parts = []
    for block in result.get("content", []):
        if block.get("type") == "text":
            parts.append(block.get("text", ""))
        elif block.get("type") == "resource":
            res = block.get("resource", {})
            parts.append(res.get("text") or "[resource %s]" % res.get("uri"))
        else:
            parts.append("[%s content: %s]" % (block.get("type"), json.dumps(block, ensure_ascii=False)[:200]))
    if not parts and "structuredContent" in result:
        parts.append(json.dumps(result["structuredContent"], ensure_ascii=False, indent=2))
    return "\n".join(parts)


PENDING_WORDS = ("排队", "执行中", "进行中", "未完成", "pending", "queued", "running")


def _parsed_candidates(result):
    candidates = []
    if isinstance(result.get("structuredContent"), dict):
        candidates.append(result["structuredContent"])
    try:
        parsed = json.loads(result_text(result))
        if isinstance(parsed, dict):
            candidates.append(parsed)
    except ValueError:
        pass
    return candidates


def find_task_id(result):
    """Return the task_id if this tool result is an 'async task started' handle, else None."""
    for obj in _parsed_candidates(result):
        tid = obj.get("task_id")
        if tid and not any(k in obj for k in ("result", "output")):
            return str(tid)
    text = result_text(result)
    if len(text) < 1000:
        m = re.search(r"task_id\W{0,5}([A-Za-z0-9_\-]{6,})", text)
        if m:
            return m.group(1)
    return None


def task_still_pending(result):
    for obj in _parsed_candidates(result):
        status = str(obj.get("status", "")).lower()
        if status:
            return status in ("pending", "queued", "running", "processing")
    text = result_text(result)
    return len(text) < 1000 and any(w in text.lower() for w in PENDING_WORDS)


def print_result(result, raw):
    if raw:
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return
    text = result_text(result)
    print(text)
    if result.get("isError"):
        sys.exit(1)


def wait_for_task(client, task_id, poll, max_wait, raw):
    print("[async task %s, polling every %ss]" % (task_id, poll), file=sys.stderr)
    deadline = time.time() + max_wait
    while True:
        result = client.call_tool(TASK_RESULT_TOOL, {"task_id": task_id})
        if not task_still_pending(result) or time.time() >= deadline:
            print_result(result, raw)
            return
        time.sleep(poll)


def cmd_tickets(client, args):
    params = {}
    for key in ("status", "keyword", "label", "assignee", "reporter", "limit", "offset"):
        value = getattr(args, key)
        if value is not None:
            params[key] = str(value)
    print_result(client.call_tool("k_mm_ticket_list", params), args.raw)


def cmd_ticket(client, args):
    params = {"ticket_id": args.ticket_id}
    if args.no_body:
        params["include_body"] = "false"
    print_result(client.call_tool("k_mm_ticket_get", params), args.raw)


def cmd_tools(client, args):
    tools = client.list_tools()
    if args.filter:
        needle = args.filter.lower()
        tools = [t for t in tools if needle in t["name"].lower() or needle in t.get("description", "").lower()]
    for t in tools:
        print(t["name"])
        desc = (t.get("description") or "").strip()
        if desc:
            for line in desc.splitlines():
                print("    " + line)
        if args.verbose:
            print("    schema: " + json.dumps(t.get("inputSchema", {}), ensure_ascii=False))
        print()


def cmd_schema(client, args):
    for t in client.list_tools():
        if t["name"] == args.tool:
            print(json.dumps(t, ensure_ascii=False, indent=2))
            return
    sys.exit("feedback_mcp: no tool named %r (see `tools`)" % args.tool)


def cmd_call(client, args):
    result = client.call_tool(args.tool, parse_tool_args(args.args))
    task_id = find_task_id(result)
    if task_id and not args.no_wait and args.tool != TASK_RESULT_TOOL:
        wait_for_task(client, task_id, args.poll, args.max_wait, args.raw)
    else:
        print_result(result, args.raw)


def cmd_task(client, args):
    if args.wait:
        wait_for_task(client, args.task_id, args.poll, args.max_wait, args.raw)
    else:
        print_result(client.call_tool(TASK_RESULT_TOOL, {"task_id": args.task_id}), args.raw)


def cmd_cancel(client, args):
    print_result(client.call_tool(TASK_CANCEL_TOOL, {"task_id": args.task_id}), args.raw)


def cmd_download(url, token, args):
    parsed = urllib.parse.urlparse(url)
    media = "%s://%s/media?file_id=%s" % (parsed.scheme, parsed.netloc, urllib.parse.quote(args.file_id))
    req = urllib.request.Request(media, headers={"Authorization": "Bearer " + token})
    with urllib.request.urlopen(req, timeout=args.timeout) as resp:
        data = resp.read()
        out = args.out
        if not out:
            disp = resp.headers.get("Content-Disposition", "")
            m = re.search(r'filename\*?=(?:UTF-8\'\')?"?([^";]+)', disp)
            out = os.path.basename(urllib.parse.unquote(m.group(1))) if m else args.file_id
    with open(out, "wb") as f:
        f.write(data)
    print("saved %d bytes to %s" % (len(data), out))


def main():
    parser = argparse.ArgumentParser(description="Playtest feedback MCP client",
                                     formatter_class=argparse.RawDescriptionHelpFormatter, epilog=__doc__)
    parser.add_argument("--timeout", type=float, default=60, help="HTTP timeout per request (s)")
    sub = parser.add_subparsers(dest="cmd", required=True)

    def add_output_opts(p):
        p.add_argument("--raw", action="store_true", help="print the full JSON-RPC result")

    def add_wait_opts(p):
        p.add_argument("--poll", type=float, default=5, help="seconds between task polls")
        p.add_argument("--max-wait", type=float, default=600, help="give up polling after this many seconds")

    p = sub.add_parser("tickets", help="list tickets")
    p.add_argument("--status", help="待创建 / 处理中 / 已修复 / ... ; comma-separated; all = every status")
    p.add_argument("--keyword", "-k", help="title/body keyword")
    p.add_argument("--label", "-l", help="any of these labels (comma or | separated)")
    p.add_argument("--assignee")
    p.add_argument("--reporter")
    p.add_argument("--limit", type=int)
    p.add_argument("--offset", type=int)
    add_output_opts(p)
    p.set_defaults(func=cmd_tickets)

    p = sub.add_parser("ticket", help="read one ticket")
    p.add_argument("ticket_id")
    p.add_argument("--no-body", action="store_true", help="fields only, no body")
    add_output_opts(p)
    p.set_defaults(func=cmd_ticket)

    p = sub.add_parser("tools", help="list tools")
    p.add_argument("filter", nargs="?")
    p.add_argument("-v", "--verbose", action="store_true")
    p.set_defaults(func=cmd_tools)

    p = sub.add_parser("schema", help="show one tool's schema")
    p.add_argument("tool")
    p.set_defaults(func=cmd_schema)

    p = sub.add_parser("call", help="call a tool")
    p.add_argument("tool")
    p.add_argument("args", nargs="*")
    p.add_argument("--no-wait", action="store_true", help="do not poll async tasks")
    add_output_opts(p)
    add_wait_opts(p)
    p.set_defaults(func=cmd_call)

    p = sub.add_parser("task", help="fetch an async task's result")
    p.add_argument("task_id")
    p.add_argument("--wait", action="store_true", help="poll until the task finishes")
    add_output_opts(p)
    add_wait_opts(p)
    p.set_defaults(func=cmd_task)

    p = sub.add_parser("cancel", help="cancel an async task")
    p.add_argument("task_id")
    add_output_opts(p)
    p.set_defaults(func=cmd_cancel)

    p = sub.add_parser("download", help="download a file by file_id")
    p.add_argument("file_id")
    p.add_argument("out", nargs="?")
    p.set_defaults(func=None)

    args = parser.parse_args()
    url, token = load_config()
    try:
        if args.cmd == "download":
            cmd_download(url, token, args)
            return
        client = McpClient(url, token, timeout=args.timeout)
        client.connect()
        args.func(client, args)
    except McpError as e:
        sys.exit("feedback_mcp: %s" % e)


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    main()
