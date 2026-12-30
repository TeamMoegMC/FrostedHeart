"""Local web page for browsing the playtest feedback tickets.

    python3 Scripts/feedback_web.py [--port 8765] [--open]

Then open http://127.0.0.1:8765/ . The page talks to this process only; this process calls the feedback
MCP server with the same configuration as Scripts/feedback_mcp.py, so the token never reaches the
browser. It listens on 127.0.0.1 only.

The page can edit a ticket's title, status, priority, assignee, version and labels (k_mm_ticket_update).
Each save sends the revision the edit started from as base_revision, so the server refuses it if
someone else changed the ticket meanwhile; afterwards the ticket is read back and the save only counts
as done if the fields really changed. The operator name defaults to "author" in
.claude/feedback-mcp.local.json, else git user.name, and can be changed on the page.

The ticket list comes in one call; labels, reporter and body need one k_mm_ticket_get per ticket.
Those are cached by revision in .claude/feedback-web-cache.json (gitignored), so after the first run
only tickets whose revision changed are fetched again. The page asks for a refresh every few minutes
while it is visible, and on the refresh button.
"""

import argparse
import calendar
import datetime
import json
import os
import re
import subprocess
import sys
import threading
import time
import webbrowser
from concurrent.futures import ThreadPoolExecutor, as_completed
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import feedback_mcp as fm  # noqa: E402

PAGE_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "feedback_web.html")
CACHE_PATH = os.path.join(fm.REPO_ROOT, ".claude", "feedback-web-cache.json")
CACHE_FORMAT = 1
PAGE_SIZE = 200
WORKERS = 8

UNSET = "(未设置)"
LIST_LINE = re.compile(
    r"^- (T-\S+)\s+\[([^\]]*)\]\s+优先级=(\S*)\s+版本=(.*?)\s+负责人=(.*?)\s+rev=(\d+)\s+"
    r"(\d{4}-\d\d-\d\d \d\d:\d\d:\d\d)\s+(.*)$")
EDITABLE = ("title", "status", "priority", "assignee", "version", "labels")
MAX_BODY = 64 * 1024
HEADER_KEYS = {
    "状态": "status", "优先级": "priority", "版本": "version", "负责人": "assignee",
    "报告人": "reporter", "标签": "labels", "创建": "created", "更新": "updated",
    "关闭": "closed", "doc_id": "doc_id", "revision": "rev",
}


def clean(value):
    value = value.strip()
    return "" if value == UNSET else value


def split_labels(value):
    return [p.strip() for p in re.split(r"[,，|]", value) if p.strip()]


def parse_list(text):
    items = []
    for line in text.splitlines():
        m = LIST_LINE.match(line.strip())
        if not m:
            continue
        tid, status, priority, version, assignee, rev, updated, title = m.groups()
        items.append({
            "id": tid, "status": status, "priority": clean(priority), "version": clean(version),
            "assignee": clean(assignee), "rev": int(rev), "updated": updated, "title": title.strip(),
        })
    return items


def parse_detail(text):
    lines = text.replace("\r\n", "\n").split("\n")
    m = re.match(r"^工单 (T-\S+)\s+(.*)$", lines[0]) if lines else None
    if not m:
        raise ValueError(text.strip()[:200] or "empty ticket")
    ticket = {"id": m.group(1), "title": m.group(2).strip(), "extra": {}}
    body_start = len(lines)
    for idx in range(1, len(lines)):
        line = lines[idx]
        if line.strip() == "---":
            body_start = idx + 1
            break
        for seg in re.split(r"\s{2,}", line.strip()):
            km = re.match(r"^([^:：]+)[:：]\s*(.*)$", seg)
            if not km:
                continue
            key, value = km.group(1).strip(), clean(km.group(2))
            field = HEADER_KEYS.get(key)
            if field == "labels":
                ticket["labels"] = split_labels(value)
            elif field == "rev":
                ticket["rev"] = int(value) if value.isdigit() else value
            elif field:
                ticket[field] = value
            else:
                ticket["extra"][key] = value
    body = lines[body_start:]
    if body and body[0].strip() == ticket["title"]:
        body = body[1:]
    while body and not body[0].strip():
        body = body[1:]
    ticket["body"] = "\n".join(body).rstrip()
    ticket.setdefault("labels", [])
    return ticket


def label_key(labels):
    return sorted({l.strip().lower() for l in labels if l.strip()})


class UpdateFailed(Exception):
    def __init__(self, message, ticket=None):
        Exception.__init__(self, message)
        self.ticket = ticket


def default_author():
    try:
        with open(fm.CONFIG_PATH, encoding="utf-8") as f:
            author = (json.load(f).get("author") or "").strip()
        if author:
            return author
    except (OSError, ValueError):
        pass
    try:
        out = subprocess.run(["git", "config", "user.name"], cwd=fm.REPO_ROOT, capture_output=True,
                             text=True, timeout=5)
        return out.stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return ""


class Store:
    def __init__(self, url, token):
        self.url = url
        self.token = token
        self.lock = threading.Lock()
        self.refresh_lock = threading.Lock()
        self.local = threading.local()
        self.pool = ThreadPoolExecutor(max_workers=WORKERS, thread_name_prefix="ticket")
        self.tickets = {}
        self.order = []
        self.version = 0
        self.tz_offset = None  # seconds the server clock is ahead of UTC
        self.state = {"loading": False, "phase": "", "done": 0, "total": 0,
                      "refreshed_at": None, "error": None}
        self._load_cache()

    # --- MCP access -------------------------------------------------------------------------
    def _client(self):
        client = getattr(self.local, "client", None)
        if client is None:
            client = fm.McpClient(self.url, self.token, timeout=30)
            client.connect()
            self.local.client = client
        return client

    def _call(self, tool, args):
        for attempt in (0, 1):
            try:
                return fm.result_text(self._client().call_tool(tool, args))
            except (fm.McpError, OSError):
                self.local.client = None  # session may have expired: reconnect once
                if attempt:
                    raise

    # --- time ---------------------------------------------------------------------------------
    def _server_offset(self):
        text = self._call("k_mm_mcp_server_time", {}).strip()
        m = re.search(r"\d{4}-\d\d-\d\d \d\d:\d\d:\d\d", text)
        if not m:
            return 0
        server = datetime.datetime.strptime(m.group(0), "%Y-%m-%d %H:%M:%S")
        diff = (server - datetime.datetime.now(datetime.timezone.utc).replace(tzinfo=None)).total_seconds()
        return int(round(diff / 900.0)) * 900

    def _epoch_ms(self, stamp):
        if not stamp or self.tz_offset is None:
            return None
        try:
            dt = datetime.datetime.strptime(stamp[:19], "%Y-%m-%d %H:%M:%S")
        except ValueError:
            return None
        return (calendar.timegm(dt.timetuple()) - self.tz_offset) * 1000

    def _stamp(self, ticket):
        if not ticket.get("created"):
            m = re.match(r"T-(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)-", ticket["id"])
            if m:
                ticket["created"] = "%s-%s-%s %s:%s:%s" % m.groups()
        ticket["created_ts"] = self._epoch_ms(ticket.get("created"))
        ticket["updated_ts"] = self._epoch_ms(ticket.get("updated"))
        ticket["closed_ts"] = self._epoch_ms(ticket.get("closed"))
        return ticket

    # --- cache --------------------------------------------------------------------------------
    def _load_cache(self):
        try:
            with open(CACHE_PATH, encoding="utf-8") as f:
                data = json.load(f)
        except (OSError, ValueError):
            return
        if data.get("format") != CACHE_FORMAT:
            return
        self.tz_offset = data.get("tz_offset")
        for t in data.get("tickets", []):
            self.tickets[t["id"]] = t
            self.order.append(t["id"])
        self.state["refreshed_at"] = data.get("saved_at")
        self.version = 1

    def _save_cache(self):
        with self.lock:
            data = {"format": CACHE_FORMAT, "saved_at": self.state["refreshed_at"],
                    "tz_offset": self.tz_offset,
                    "tickets": [self.tickets[i] for i in self.order if self.tickets[i].get("detail_loaded")]}
        tmp = CACHE_PATH + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(data, f, ensure_ascii=False)
        os.replace(tmp, CACHE_PATH)

    # --- refresh ------------------------------------------------------------------------------
    def _list_all(self):
        seen, items, offset = set(), [], 0
        while True:
            text = self._call("k_mm_ticket_list", {"status": "all", "limit": str(PAGE_SIZE), "offset": str(offset)})
            page = parse_list(text)
            if not page and not text.startswith("工单"):
                raise fm.McpError("unexpected ticket list reply: " + text[:200])
            for item in page:
                if item["id"] not in seen:
                    seen.add(item["id"])
                    items.append(item)
            offset += len(page)
            if len(page) < PAGE_SIZE:
                return items

    def _fetch(self, tid):
        return parse_detail(self._call("k_mm_ticket_get", {"ticket_id": tid}))

    def _set_state(self, **kw):
        with self.lock:
            self.state.update(kw)
            self.version += 1

    def refresh(self):
        if not self.refresh_lock.acquire(blocking=False):
            return False
        try:
            self._set_state(loading=True, phase="list", done=0, total=0, error=None)
            if self.tz_offset is None:
                self.tz_offset = self._server_offset()
            listed = self._list_all()
            stale = []
            with self.lock:
                merged = {}
                for item in listed:
                    old = self.tickets.get(item["id"])
                    if old and old.get("rev") == item["rev"] and old.get("detail_loaded"):
                        merged[item["id"]] = old
                        continue
                    ticket = dict(old or {})
                    ticket.update(item)
                    ticket["detail_loaded"] = False
                    merged[item["id"]] = self._stamp(ticket)
                    stale.append(item["id"])
                self.tickets = merged
                self.order = [item["id"] for item in listed]
                self.state.update(phase="detail", total=len(stale))
                self.version += 1
            failures = []
            futures = {self.pool.submit(self._fetch, tid): tid for tid in stale}
            for fut in as_completed(futures):
                tid = futures[fut]
                try:
                    detail = fut.result()
                except Exception as e:  # keep going; report at the end
                    failures.append("%s: %s" % (tid, e))
                    detail = None
                with self.lock:
                    ticket = self.tickets.get(tid)
                    if ticket is not None and detail is not None:
                        ticket.update(detail)
                        ticket["detail_loaded"] = True
                        self._stamp(ticket)
                    self.state["done"] += 1
                    self.version += 1
            self._set_state(refreshed_at=int(time.time() * 1000))
            self._save_cache()
            if failures:
                self._set_state(error="%d 张工单详情拉取失败：%s" % (len(failures), "; ".join(failures[:3])))
            return True
        except Exception as e:
            self._set_state(error=str(e))
            return False
        finally:
            self._set_state(loading=False, phase="")
            self.refresh_lock.release()

    def update_ticket(self, tid, changes, base_revision, author, message):
        """Apply field changes; returns (ticket, server reply). Raises UpdateFailed if not applied."""
        args = {"ticket_id": tid}
        wanted = {}
        for key in EDITABLE:
            if key not in changes:
                continue
            value = changes[key]
            if key == "labels":
                labels = value if isinstance(value, list) else re.split(r"[,，|]", str(value))
                labels = [l.strip() for l in labels if str(l).strip()]
                wanted[key] = labels
                args[key] = ",".join(labels)
                continue
            value = str(value if value is not None else "").strip()
            if key == "title" and (not value or "\n" in value):
                raise UpdateFailed("标题不能为空，也不能有换行")
            if key in ("status", "priority") and not value:
                raise UpdateFailed("%s 不能为空" % key)
            wanted[key] = value
            args[key] = value
        if not wanted:
            raise UpdateFailed("没有要修改的字段")
        if base_revision is not None:
            args["base_revision"] = str(base_revision)
        if author:
            args["author"] = str(author).strip()[:64]
        if message:
            args["message"] = str(message).strip()[:500]

        reply = self._call("k_mm_ticket_update", args).strip()
        detail = self._fetch(tid)
        with self.lock:
            ticket = self.tickets.get(tid)
            if ticket is None:
                ticket = {"id": tid}
                self.tickets[tid] = ticket
                self.order.insert(0, tid)
            ticket.update(detail)
            ticket["detail_loaded"] = True
            self._stamp(ticket)
            self.version += 1
            snapshot = dict(ticket)
        self._save_cache()
        mismatched = [k for k, v in wanted.items()
                      if (label_key(snapshot.get(k) or []) != label_key(v) if k == "labels"
                          else (snapshot.get(k) or "") != v)]
        if mismatched:
            raise UpdateFailed(reply or "服务器没有应用修改（%s）" % ", ".join(mismatched), snapshot)
        return snapshot, reply

    def refresh_async(self):
        if self.refresh_lock.locked():
            return False
        threading.Thread(target=self.refresh, daemon=True).start()
        return True

    def snapshot(self, with_tickets):
        with self.lock:
            out = {"version": self.version, "state": dict(self.state)}
            if with_tickets:
                out["tickets"] = [self.tickets[i] for i in self.order]
        return out


class Handler(BaseHTTPRequestHandler):
    store = None
    allowed_hosts = set()
    author = ""
    server_version = "FeedbackTickets/1.0"

    def log_message(self, fmt, *args):
        pass

    def _send(self, code, body, ctype):
        if isinstance(body, str):
            body = body.encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _json(self, obj):
        self._send(200, json.dumps(obj, ensure_ascii=False), "application/json; charset=utf-8")

    def _host_ok(self):
        # Refuse requests whose Host is not ours (DNS rebinding from some web page).
        if self.headers.get("Host", "") in self.allowed_hosts:
            return True
        self._send(403, "forbidden", "text/plain; charset=utf-8")
        return False

    def do_GET(self):
        if not self._host_ok():
            return
        path = urlparse(self.path).path
        if path in ("/", "/index.html"):
            with open(PAGE_PATH, encoding="utf-8") as f:
                self._send(200, f.read(), "text/html; charset=utf-8")
        elif path == "/api/tickets":
            self._json(self.store.snapshot(True))
        elif path == "/api/state":
            self._json(self.store.snapshot(False))
        elif path == "/api/config":
            self._json({"author": self.author})
        else:
            self._send(404, "not found", "text/plain; charset=utf-8")

    def _read_json(self):
        # Writes must be same-origin JSON: a cross-site form cannot send application/json, and a
        # cross-site fetch with it needs a CORS preflight this server never answers.
        origin = self.headers.get("Origin")
        if origin and urlparse(origin).netloc not in self.allowed_hosts:
            raise ValueError("cross-origin request refused")
        if not self.headers.get("Content-Type", "").startswith("application/json"):
            raise ValueError("expected application/json")
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0 or length > MAX_BODY:
            raise ValueError("bad request body size")
        return json.loads(self.rfile.read(length).decode("utf-8"))

    def _json_status(self, code, obj):
        self._send(code, json.dumps(obj, ensure_ascii=False), "application/json; charset=utf-8")

    def do_POST(self):
        if not self._host_ok():
            return
        path = urlparse(self.path).path
        if path == "/api/refresh":
            self._json({"started": self.store.refresh_async()})
        elif path == "/api/ticket/update":
            try:
                req = self._read_json()
            except ValueError as e:
                return self._json_status(400, {"ok": False, "error": str(e)})
            tid = str(req.get("id") or "")
            if not re.match(r"^T-[0-9A-Za-z-]+$", tid):
                return self._json_status(400, {"ok": False, "error": "bad ticket id"})
            try:
                ticket, reply = self.store.update_ticket(
                    tid, req.get("changes") or {}, req.get("base_revision"), req.get("author"), req.get("message"))
            except UpdateFailed as e:
                return self._json_status(409, {"ok": False, "error": str(e), "ticket": e.ticket})
            except (fm.McpError, OSError, ValueError) as e:
                return self._json_status(502, {"ok": False, "error": "调用工单服务失败：%s" % e})
            self._json({"ok": True, "ticket": ticket, "reply": reply})
        else:
            self._send(404, "not found", "text/plain; charset=utf-8")


def main():
    parser = argparse.ArgumentParser(description="Local web page for the playtest feedback tickets")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--open", action="store_true", help="open the page in the default browser")
    args = parser.parse_args()

    url, token = fm.load_config()
    store = Store(url, token)
    Handler.store = store
    Handler.allowed_hosts = {"127.0.0.1:%d" % args.port, "localhost:%d" % args.port}
    Handler.author = default_author()
    httpd = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    store.refresh_async()
    page = "http://127.0.0.1:%d/" % args.port
    print("feedback tickets: " + page, flush=True)
    if args.open:
        webbrowser.open(page)
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
