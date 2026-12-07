#!/usr/bin/env python3
"""实验台实机测试：通过 AgentBridge 开发客户端逐项检查实验台、构建模式、方块上方显示、研究所岗位与研究员布置。

Live validation of the experiment table through the AgentBridge dev client.

Start the client first, from the repository root, and wait for the title screen:

    ./gradlew runClient -I Scripts/dev_client_bridge.init.gradle

Then run every scenario, or a few of them:

    python3 Scripts/experiment_table_validation.py [--twr PACK_DIR] [--only no_site,returns] [--world NAME]

Rules the script keeps (see the repository's agent notes):

- Every test world is a new save under run/saves. The flat scenarios create one with 'newworld'; the institute
  scenarios (crewed, prepared) each copy their source save (default institute-fresh) to a new name first. Existing
  saves are never changed.
- The test datapack testpacks/experiment-table is copied into the test world. With --twr, the knowledge data and tags
  of The Winter Rescue's kubejs/data/the_winter_rescue are assembled into a second datapack, twr-research.
- The GUI scale is switched with the bridge's 'guiscale' command for the wide and compact layouts and set back to
  the value in run/options.txt at the end.

Screenshots and result.json go to build/experiment-table-validation/. Each check is recorded with what was seen;
the script goes on after a failed check so one run shows every problem. The screenshots still need a human (or
agent) look: the HUD, the in-world outline and the text above the table are only visible there.
"""
import argparse
import copy
import hashlib
import json
import re
import shutil
import sys
import time
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(HERE))
from agent_client import send  # noqa: E402

RUN = ROOT / "run"
AGENT = RUN / "agent"
SAVES = RUN / "saves"
PACK = ROOT / "testpacks" / "experiment-table"
OUT = ROOT / "build" / "experiment-table-validation"

FLOOR = 63  # the stone pads are built in the air above the superflat ground
Y = FLOOR + 1
NS = "experiment_test"


class Failed(Exception):
    """A step that the rest of a scenario cannot do without."""


# ---------------------------------------------------------------------------------------------------------------------
# Bridge access


class Bridge:
    def __init__(self, timeout, directory=None, name="Dev"):
        self.timeout = timeout
        self.directory = Path(directory) if directory else AGENT
        self.name = name
        self.trace = []

    def run(self, command, timeout=None, check=True):
        result = send(str(self.directory), command, timeout or self.timeout)
        self.trace.append(
            {"client": self.name, "command": command, "ok": result.get("ok"), "error": result.get("error")})
        if check and not result.get("ok"):
            raise Failed(f"{command}: {result.get('error')}")
        return result

    def cmd(self, *commands):
        """Runs chat commands; returns every reply."""
        replies = []
        for command in commands:
            replies += self.run("command " + command).get("messages", [])
        return replies

    def wait(self, ticks):
        self.run(f"wait {ticks}", timeout=max(self.timeout, ticks / 20 + 60))

    def screen(self):
        return self.run("screen")["screen"]

    def cui_get(self, field, selector=".ExperimentTableScreen"):
        return self.run("cui-get " + json.dumps({"selector": selector, "field": field}))["value"]

    def click(self, x, y, button="left"):
        self.run(f"click {int(x)} {int(y)} {button}")

    def move(self, x, y):
        self.run(f"move {int(x)} {int(y)}")


def elements(tree):
    """Every CUI element of a 'screen' description, depth first."""
    if not isinstance(tree, dict):
        return
    yield tree
    for child in tree.get("children", []) if isinstance(tree.get("children"), list) else []:
        yield from elements(child)


def center(rect):
    return rect[0] + rect[2] // 2, rect[1] + rect[3] // 2


# ---------------------------------------------------------------------------------------------------------------------
# Server state of a table, read with /data get block


def section(text, key):
    """The bracketed SNBT value of the first `key: {` or `key: [` in text."""
    match = re.search(r"\b" + re.escape(key) + r": ([\[{])", text)
    if not match:
        return ""
    start, depth, quoted, escaped = match.start(1), 0, False, False
    for i in range(start, len(text)):
        ch = text[i]
        if quoted:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == '"':
                quoted = False
        elif ch == '"':
            quoted = True
        elif ch in "[{":
            depth += 1
        elif ch in "]}":
            depth -= 1
            if depth == 0:
                return text[start:i + 1]
    return text[start:]


def compounds(text):
    """The top-level compounds of an SNBT list, in order. Keys inside a compound come in no fixed order."""
    out, depth, start, quoted, escaped = [], 0, -1, False, False
    for i, ch in enumerate(text):
        if quoted:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == '"':
                quoted = False
        elif ch == '"':
            quoted = True
        elif ch in "[{":
            depth += 1
            if ch == "{" and depth == 2:
                start = i
        elif ch in "]}":
            if ch == "}" and depth == 2 and start >= 0:
                out.append(text[start:i + 1])
                start = -1
            depth -= 1
    return out


def items(text):
    """(item id, count) of every stack in an SNBT item list, or in a handler's Items list."""
    listing = section(text, "Items") if text.startswith("{") else text
    stacks = []
    for stack in compounds(listing):
        item, count = re.search(r'\bid: "([^"]+)"', stack), re.search(r"\bCount: (\d+)b", stack)
        if item:
            stacks.append((item.group(1), int(count.group(1)) if count else 1))
    return stacks


class TableState:
    def __init__(self, raw):
        self.raw = raw

    def string(self, key):
        match = re.search(r"\b" + key + r': "([^"]*)"', self.raw)
        return match.group(1) if match else ""

    def number(self, key):
        match = re.search(r"\b" + key + r": (-?\d+)", self.raw)
        return int(match.group(1)) if match else 0

    @property
    def status(self):
        return self.string("status")

    @property
    def reason(self):
        return self.string("reason")

    @property
    def tone(self):
        return self.string("tone")

    @property
    def message(self):
        return self.string("message")

    @property
    def requirement(self):
        return self.string("requirement")

    def stacks(self, key):
        return items(section(self.raw, key))

    def lines(self):
        """Report lines: (key, ok, tier, [argument values])."""
        out = []
        for line in compounds(section(section(self.raw, "report"), "lines")):
            key, ok, tier = re.search(r'\bkey: "([^"]+)"', line), re.search(r"\bok: ([01])b", line), re.search(
                r'\btier: "(\w+)"', line)
            if key:
                out.append((key.group(1), bool(ok and ok.group(1) == "1"), tier.group(1) if tier else "",
                            re.findall(r'value: "([^"]*)"', section(line, "args"))))
        return out

    def line(self, key):
        return next((line for line in self.lines() if line[0] == key), None)

    def holds(self):
        """The benches the started run holds: (position as a long, role)."""
        return [(re.search(r"\bpos: (-?\d+)L", hold).group(1), re.search(r'\brole: "(\w+)"', hold).group(1))
                for hold in compounds(section(self.raw, "holds")) if "role:" in hold]

    def summary(self):
        return {"status": self.status, "reason": self.reason, "tone": self.tone, "message": self.message,
                "progress": self.number("progress"), "duration": self.number("duration"),
                "holds": self.holds(), "legacy": self.stacks("legacy_items"),
                "lines": [f"{'+' if ok else '-'}{key}{args}" for key, ok, _tier, args in self.lines()]}


class BenchState:
    """An experiment bench as the server has it: what lies on it and what lock it carries."""

    def __init__(self, raw):
        self.raw = raw
        item = section(raw, "item")
        found, count = re.search(r'\bid: "([^"]+)"', item), re.search(r"\bCount: (\d+)b", item)
        self.item = found.group(1) if found else ""
        self.count = int(count.group(1)) if found and count else 0
        lock = re.search(r'\bkind: "(\w+)"', section(raw, "lock"))
        self.lock = lock.group(1) if lock else ""

    def __repr__(self):
        return f"{self.item or 'empty'}×{self.count}{' ' + self.lock if self.lock else ''}"


# ---------------------------------------------------------------------------------------------------------------------
# Scenario context


class Context:
    def __init__(self, bridge, args):
        self.b = bridge
        self.args = args
        self.results = {"started": time.strftime("%Y-%m-%d %H:%M:%S"), "scenarios": {}}
        self.scenario = None
        self.counter = [0]

    def other(self, bridge):
        """The same run seen from another client: checks and screenshots go to the same scenario."""
        twin = copy.copy(self)
        twin.b = bridge
        return twin

    # -- bookkeeping

    def begin(self, name):
        self.scenario = {"checks": [], "screenshots": [], "notes": []}
        self.results["scenarios"][name] = self.scenario
        print(f"\n=== {name}", flush=True)

    def check(self, name, ok, detail=None):
        self.scenario["checks"].append({"check": name, "ok": bool(ok), "detail": detail})
        print(f"  [{'ok' if ok else 'FAIL'}] {name}" + (f"  — {detail}" if detail is not None and not ok else ""),
              flush=True)
        return ok

    def note(self, text):
        self.scenario["notes"].append(text)
        print(f"  · {text}", flush=True)

    def shot(self, name, chat=False):
        """A screenshot; the script's own /data replies are cleared from the chat first unless chat is wanted."""
        if not chat:
            self.b.run("clearchat")
        result = self.b.run("screenshot " + name, timeout=60)
        self.counter[0] += 1
        who = "" if self.b.name == "Dev" else self.b.name.lower() + "-"
        target = OUT / f"{self.args.label + '-' if self.args.label else ''}{self.counter[0]:02d}-{who}{name}.png"
        shutil.copyfile(result["file"], target)
        self.scenario["screenshots"].append(target.name)
        print(f"  ▣ {target.relative_to(ROOT)}", flush=True)
        return target

    # -- world

    def table(self, pos):
        replies = self.b.cmd(f"/data get block {pos[0]} {pos[1]} {pos[2]}")
        for reply in replies:
            if "status:" in reply and "{" in reply:
                return TableState(reply[reply.find("{"):])
        raise Failed(f"no table data at {pos}: {replies}")

    def wait_table(self, pos, predicate, ticks, step=20):
        state = self.table(pos)
        waited = 0
        while not predicate(state) and waited < ticks:
            self.b.wait(step)
            waited += step + 20  # each /data reply takes another second
            state = self.table(pos)
        return state

    def pad(self, cx, cz, radius, clear=8):
        """A stone floor with air above, two blocks wider than the site on every side."""
        r = radius + 2
        # Commands only reach loaded chunks: go there first.
        self.b.cmd(f"/tp @s {cx + 0.5} {Y + clear + 4} {cz + 0.5}")
        self.b.wait(30)
        self.b.cmd(f"/fill {cx - r} {FLOOR} {cz - r} {cx + r} {FLOOR} {cz + r} minecraft:stone",
                   f"/fill {cx - r} {Y} {cz - r} {cx + r} {Y + clear} {cz + r} minecraft:air")

    def lookout(self, pos, back=8, up=5):
        """Stands on a glass block outside the site, looking at the table: the box, HUD and label in one view."""
        x, y, z = pos
        self.b.cmd(f"/setblock {x} {y + up - 1} {z - back} minecraft:glass",
                   f"/tp @s {x + 0.5} {y + up} {z - back + 0.5}")
        self.b.run(f"lookat {x} {y} {z}")
        self.b.wait(10)

    # -- the table screen

    def open_table(self, pos, stand):
        self.close()
        self.b.cmd(f"/tp @s {stand[0]} {stand[1]} {stand[2]}")
        self.b.run(f"lookat {pos[0]} {pos[1]} {pos[2]}")
        self.b.run("key key.mouse.right")
        self.b.wait(10)
        screen = self.b.screen()
        if screen.get("cui", {}).get("type") != "ExperimentTableScreen":
            raise Failed(f"the table screen did not open: {screen.get('type')} {screen.get('cui', {}).get('type')}")
        return screen

    def close(self):
        """Closes whatever screen is open (Escape with no screen would open the pause menu instead)."""
        for _ in range(3):
            if not self.b.run("state")["state"].get("screen"):
                return
            self.b.run("key escape", check=False)
            self.b.wait(5)

    def buttons(self, screen=None):
        screen = screen or self.b.screen()
        return [e for e in elements(screen.get("cui", {})) if e.get("type") == "JournalButton"]

    def button(self, label, screen=None):
        for element in self.buttons(screen):
            if element.get("title", "").startswith(label):
                return element
        return None

    def press(self, label, expect_enabled=True):
        element = self.button(label)
        if element is None:
            raise Failed(f"no button '{label}': {[e.get('title') for e in self.buttons()]}")
        enabled = element.get("enabled", True)
        if expect_enabled is not None and enabled != expect_enabled:
            self.check(f"button '{label}' {'enabled' if expect_enabled else 'disabled'}", False, element)
        self.b.click(*center(element["rect"]))
        self.b.wait(10)
        return element

    def view(self, title):
        """Shows the experiment whose title (requirement title) is given: the list row, or the compact arrows."""
        options = self.b.cui_get("options").split("Option[")[1:]
        index = next((i for i, text in enumerate(options) if title in text), -1)
        if index < 0:
            raise Failed(f"'{title}' is not among the table's experiments")
        screen = self.b.screen()
        listing = next((e for e in elements(screen["cui"]) if e.get("type", "").endswith("$ListView")), None)
        if listing is not None:
            x, y, w, h = listing["rect"]
            visible = max(1, h // 30)
            scroll = max(0, index - visible + 1)
            for _ in range(scroll):
                self.b.run(f"scroll {x + w // 2} {y + h // 2} -1")
            self.b.click(x + 30, y + (index - scroll) * 30 + 15)
        else:
            viewed = int(self.b.cui_get("viewed"))
            steps = (index - viewed) % len(options)
            for _ in range(steps):
                self.press("›", expect_enabled=None)
        self.b.wait(5)
        return index

    def row_preview(self, title):
        """The list row's own site button (the design's 'build the experiment space' beside every experiment)."""
        options = self.b.cui_get("options").split("Option[")[1:]
        index = next(i for i, text in enumerate(options) if title in text)
        screen = self.b.screen()
        listing = next(e for e in elements(screen["cui"]) if e.get("type", "").endswith("$ListView"))
        x, y, w, _h = listing["rect"]
        self.b.click(x + w - 2 - 13 // 2, y + index * 30 + 3 + 13 // 2)
        self.b.wait(10)

    # -- experiment benches

    def bench(self, pos, item=None, count=1):
        """An experiment bench at pos; with an item, the player puts it on the way a player would."""
        x, y, z = pos
        self.b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_bench")
        if item:
            self.use_bench(pos, item, count)

    def use_bench(self, pos, item=None, count=1, sneak=False):
        """Uses a bench from two blocks south, aiming at its top board: holding the item, or empty-handed to take its
        stack back. The cell two blocks south of the bench must be free to stand in."""
        x, y, z = pos
        self.close()
        held = f"{item} {count}" if item else "minecraft:air"
        self.b.cmd(f"/item replace entity @s weapon.mainhand with {held}", f"/tp @s {x + 0.5} {y} {z + 2.5}")
        self.b.run(f"lookat {x + 0.5} {y + 0.97} {z + 0.5} exact")
        if sneak:
            self.b.run("sneak on")
        self.b.run("key key.mouse.right")
        if sneak:
            self.b.run("sneak off")
        self.b.wait(5)

    def bench_state(self, pos):
        x, y, z = pos
        for reply in self.b.cmd(f"/data get block {x} {y} {z}"):
            if "{" in reply:
                return BenchState(reply[reply.find("{"):])
        raise Failed(f"no bench data at {pos}")

    def held_item(self):
        """The item in the player's main hand, read on the server: (id, count) or None."""
        for reply in self.b.cmd("/data get entity @s SelectedItem"):
            item, count = re.search(r'\bid: "([^"]+)"', reply), re.search(r"\bCount: (\d+)b", reply)
            if item:
                return item.group(1), int(count.group(1)) if count else 1
        return None

    def view_text(self):
        return self.b.cui_get("view")

    def start_research(self, project):
        replies = self.b.cmd(f"/knowledge research start {project}")
        return any("SUCCESS" in r for r in replies), replies


# ---------------------------------------------------------------------------------------------------------------------
# Setup


def install_packs(world, twr):
    datapacks = SAVES / world / "datapacks"
    datapacks.mkdir(parents=True, exist_ok=True)
    target = datapacks / "experiment-table"
    if target.exists():
        shutil.rmtree(target)
    shutil.copytree(PACK, target)
    if twr:
        source = Path(twr) / "kubejs" / "data" / "the_winter_rescue"
        pack = datapacks / "twr-research"
        if pack.exists():
            shutil.rmtree(pack)
        for part in ("frostedresearch", "tags"):
            shutil.copytree(source / part, pack / "data" / "the_winter_rescue" / part)
        (pack / "pack.mcmeta").write_text(json.dumps(
            {"pack": {"pack_format": 15, "description": "The Winter Rescue knowledge data, test copy"}}),
            encoding="utf-8")
        # The pack defines this tag in a KubeJS server script, which the dev client does not run.
        tag = pack / "data" / "the_winter_rescue" / "tags" / "items" / "cogwheels.json"
        tag.parent.mkdir(parents=True, exist_ok=True)
        tag.write_text(
            json.dumps({"replace": False, "values": [{"id": f"steampowered:{metal}_cogwheel", "required": False}
                                                     for metal in ("bronze", "cast_iron", "steel")]}), encoding="utf-8")
        for project in TWR_LATER_STAGES:
            later_stage_copy(source / "frostedresearch" / "knowledge" / "projects" / f"{project}.json", pack, project)


TWR_LATER_STAGES = ("mechanical_bellows", "fluid_transport")


def later_stage_copy(source, pack, project):
    """A one-stage test project holding the pack's experiment task verbatim, for a task that sits behind earlier stages."""
    definition = json.loads(source.read_text(encoding="utf-8"))
    found = []

    def walk(node):
        if isinstance(node, dict):
            if node.get("type") == "experiment":
                found.append(node)
            for value in node.values():
                walk(value)
        elif isinstance(node, list):
            for value in node:
                walk(value)

    walk(definition.get("stages", []))
    if not found:
        raise Failed(f"{source.name} has no experiment task")
    requirement = json.loads(json.dumps(found[0]))
    requirement["title"] = f"TWR：{project}"
    access = json.loads(
        (PACK / "data" / NS / "frostedresearch" / "knowledge" / "projects" / "base_site.json").read_text(
            encoding="utf-8"))["access"]
    root = pack / "data" / "twr_test" / "frostedresearch" / "knowledge"
    (root / "projects").mkdir(parents=True, exist_ok=True)
    (root / "results").mkdir(parents=True, exist_ok=True)
    (root / "projects" / f"{project}.json").write_text(json.dumps({
        "title": f"TWR 测试：{project}", "body": f"整合包 {project} 的实验任务原样搬到单阶段项目里。",
        "results": [f"twr_test:{project}_result"], "access": access, "requirements": [requirement]}, ensure_ascii=False,
        indent=2), encoding="utf-8")
    (root / "results" / f"{project}_result.json").write_text(json.dumps({
        "title": f"{project} 测试结论", "body": "测试。",
        "result": {"type": "finding", "id": f"twr_test:{project}_result"}},
        ensure_ascii=False, indent=2), encoding="utf-8")


def option_setting(name):
    for line in (RUN / "options.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith(name + ":"):
            return line.split(":", 1)[1]
    return ""


def gui_scale_setting():
    for line in (RUN / "options.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("guiScale:"):
            return int(line.split(":", 1)[1])
    return 0


def setup_flat(ctx):
    ctx.begin("setup")
    b = ctx.b
    if b.run("state")["state"].get("inWorld"):
        ctx.close()
        b.run("disconnect", timeout=180)
    world = ctx.args.world
    if (SAVES / world).exists() and not ctx.args.reuse:
        raise Failed(f"run/saves/{world} exists; pass --world with a new name, or --reuse for a world this script made")
    if (SAVES / world).exists():
        b.run(f"world {world}", timeout=900)
    else:
        b.run(f"newworld {world} flat", timeout=900)
    install_packs(world, ctx.args.twr)
    b.cmd("/reload")
    b.wait(60)
    enabled = " ".join(b.cmd("/datapack list enabled"))
    ctx.check("test datapack enabled", "experiment-table" in enabled, enabled)
    if ctx.args.twr:
        ctx.check("TWR research datapack enabled", "twr-research" in enabled, enabled)
    b.cmd("/gamerule doDaylightCycle false", "/gamerule doWeatherCycle false", "/gamerule doMobSpawning false",
          "/weather clear", "/time set 6000", "/clear @s")
    projects = ["no_site", "base_site", "enclosed_room", "open_air", "animals", "returns", "refund", "breakage",
                "preview",
                "benches_extra", "benches_split", "benches_tag", "benches_products", "overlap", "offline"]
    if ctx.args.twr:
        projects += ["the_winter_rescue:prospecting"] + [f"twr_test:{project}" for project in TWR_LATER_STAGES]
    for project in projects:
        name = project if ":" in project else f"{NS}:{project}"
        ok, replies = ctx.start_research(name)
        if ctx.args.reuse:
            # A reused world may have finished some of them already.
            ctx.note(f"research {name}: {'open' if ok else ' '.join(replies)[-80:]}")
        else:
            ctx.check(f"research {name} started", ok, replies)
    scale = b.run("guiscale 4")
    ctx.note(f"GUI {scale.get('gui')} at scale {scale.get('guiScale')}")


# ---------------------------------------------------------------------------------------------------------------------
# Scenarios in the flat world. Every table sits on its own pad, 30 blocks apart.


def no_site(ctx):
    """A definition with a material but no site gets the default 5×5×5 site; the clay goes on a bench and becomes a brick."""
    ctx.begin("no_site")
    b, pos = ctx.b, (0, Y, 0)
    ctx.pad(0, 0, 2)
    b.cmd(f"/setblock {pos[0]} {pos[1]} {pos[2]} frostedresearch:experiment_table")
    log = (RUN / "logs" / "latest.log").read_text(encoding="utf-8", errors="replace")
    ctx.check("loading warned about the missing site", "has materials or products but no site" in log, None)
    ctx.open_table(pos, (0.5, Y, -1.5))
    ctx.view("无场地试验")
    ctx.shot("no-site-unbound-wide")
    ctx.press("选用这项实验")
    state = ctx.table(pos)
    need = state.line("bench.need")
    ctx.check("selected → preparing, with the default site and one bench asked for", state.status == "PREPARING"
              and state.line("site.floor") is not None and need is not None and need[3][:1] == ["1"], state.summary())
    ctx.check("cannot start without the clay on a bench",
              ctx.button("开始实验") and not ctx.button("开始实验").get("enabled", True),
              ctx.button("开始实验"))
    ctx.bench((0, Y, 2), "minecraft:clay_ball", 1)
    bench = ctx.bench_state((0, Y, 2))
    ctx.check("using the bench with clay in hand puts it on", bench.item == "minecraft:clay_ball" and bench.count == 1,
              bench)
    ctx.open_table(pos, (0.5, Y, -1.5))
    b.wait(20)
    ctx.check("start enabled with the clay on its bench",
              ctx.button("开始实验") and ctx.button("开始实验").get("enabled", True), ctx.button("开始实验"))
    ctx.shot("no-site-ready-wide")
    ctx.press("开始实验")
    state = ctx.table(pos)
    bench = ctx.bench_state((0, Y, 2))
    ctx.check("running; the clay stays on its locked bench until the end", state.status == "RUNNING"
              and bench.item == "minecraft:clay_ball" and bench.lock == "SUPPLY", (state.summary(), bench))
    b.wait(20)
    ctx.shot("no-site-running-wide")
    ctx.close()
    # Wait without polling, so the chat shows only the completion notice next to the popup.
    b.run("clearchat")
    b.wait(70)
    ctx.shot("no-site-completed-notice", chat=True)
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 200)
    bench = ctx.bench_state((0, Y, 2))
    ctx.check("completed: the clay is used up and the brick lies on its bench", state.message == "completed"
              and bench.item == "minecraft:brick" and bench.count == 1 and not bench.lock, (state.summary(), bench))
    replies = " ".join(b.run("messages").get("messages", [])[-12:])
    ctx.check("team told of the completion", "实验完成" in replies, replies[-400:])
    ctx.lookout(pos, back=4, up=2)
    ctx.shot("no-site-completed-label")


def base_site(ctx):
    """Base needs only: floor and openness; preview colours, pause on a broken floor, resume."""
    ctx.begin("base_site")
    b, (x, y, z) = ctx.b, (30, Y, 0)
    pos = (x, y, z)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("基本场地试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    ctx.check("flat empty site is green", state.tone == "GOOD", state.summary())
    ctx.shot("base-site-ready-wide")
    ctx.press("构建实验空间")
    ctx.check("preview closes the screen", not b.screen().get("cui"), None)
    ctx.lookout(pos)
    b.wait(20)
    ctx.shot("base-site-preview-green")
    b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:air", f"/setblock {x - 2} {FLOOR} {z - 1} minecraft:air")
    b.wait(30)
    state = ctx.table(pos)
    floor = state.line("site.floor")
    ctx.check("two holes in the floor are red",
              state.tone == "BAD" and floor and not floor[1] and floor[3][:1] == ["23"], state.summary())
    ctx.shot("base-site-preview-red-floor")
    b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:stone", f"/setblock {x - 2} {FLOOR} {z - 1} minecraft:stone",
          f"/fill {x - 2} {y} {z - 2} {x + 2} {y + 2} {z + 2} minecraft:oak_planks replace minecraft:air")
    b.wait(30)
    state = ctx.table(pos)
    ctx.check("a crowded site is red on openness",
              state.tone == "BAD" and state.line("site.openness") and not state.line("site.openness")[1],
              state.summary())
    ctx.shot("base-site-preview-crowded")
    b.cmd(f"/fill {x - 2} {y} {z - 2} {x + 2} {y + 2} {z + 2} minecraft:air replace minecraft:oak_planks")
    b.wait(30)
    ctx.check("cleared site is green again", ctx.table(pos).tone == "GOOD", ctx.table(pos).summary())
    # Back into the screen from the preview, and start.
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.press("开始实验")
    ctx.close()
    ctx.lookout(pos)
    b.wait(40)
    ctx.shot("base-site-running-world")
    b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:air")
    state = ctx.wait_table(pos, lambda s: s.status == "PAUSED", 140)
    ctx.check("a broken floor pauses the run", state.status == "PAUSED" and state.reason.startswith("site"),
              state.summary())
    replies = " ".join(b.run("messages").get("messages", [])[-8:])
    ctx.check("nearby players told of the pause", "暂停" in replies, replies[-300:])
    ctx.shot("base-site-paused-world")
    b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:stone")
    state = ctx.wait_table(pos, lambda s: s.status == "RUNNING", 140)
    ctx.check("mending the floor resumes it", state.status == "RUNNING", state.summary())
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 400)
    ctx.check("completed", state.message == "completed", state.summary())
    b.wait(30)
    ctx.shot("base-site-after-completion")
    ctx.note("after completion the preview should have ended by itself: no HUD and no outline in the last screenshot")


def enclosed_room(ctx):
    """Enclosed room, room limits and a block; the row's site button selects on an unbound table; one leak."""
    ctx.begin("enclosed_room")
    b, (x, y, z) = ctx.b, (60, Y, 0)
    pos = (x, y, z)
    ctx.pad(x, z, 3)
    # Walls one block outside the 5×5 box, roof right above its top (box y..y+4).
    b.cmd(f"/fill {x - 3} {y} {z - 3} {x + 3} {y + 5} {z + 3} minecraft:stone_bricks",
          f"/fill {x - 2} {y} {z - 2} {x + 2} {y + 4} {z + 2} minecraft:air",
          f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.row_preview("封闭房间试验")
    state = ctx.table(pos)
    ctx.check("row site button on an unbound table selects it",
              state.status == "PREPARING" and state.requirement == "run", state.summary())
    b.wait(20)
    state = ctx.table(pos)
    block = state.line("site.block")
    ctx.check("missing crafting table is orange", state.tone == "WARN" and block and not block[1], state.summary())
    b.cmd(f"/tp @s {x - 1.5} {y} {z - 1.5}")
    b.run(f"lookat {x + 2} {y + 1} {z + 2}")
    b.wait(10)
    ctx.shot("enclosed-preview-missing-block")
    b.cmd(f"/setblock {x + 1} {y} {z + 1} minecraft:crafting_table")
    b.wait(30)
    state = ctx.table(pos)
    ctx.check("room with the crafting table is green", state.tone == "GOOD", state.summary())
    ctx.check("room size line reads 25 floor cells",
              any(k == "site.room.area" and a[:1] == ["25"] for k, _o, _t, a in state.lines()),
              state.summary())
    ctx.shot("enclosed-preview-green")
    b.cmd(f"/setblock {x + 1} {y + 5} {z - 1} minecraft:air")
    b.wait(30)
    state = ctx.table(pos)
    leak = state.line("site.leaky")
    ctx.check("one roof hole is one leak", state.tone == "WARN" and leak and leak[3][:1] == ["1"], state.summary())
    b.run(f"lookat {x + 1} {y + 5} {z - 1}")
    b.wait(10)
    ctx.shot("enclosed-preview-leak")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.shot("enclosed-leak-wide")
    b.cmd(f"/setblock {x + 1} {y + 5} {z - 1} minecraft:stone_bricks")
    b.wait(30)
    ctx.check("mended roof is green", ctx.table(pos).tone == "GOOD", ctx.table(pos).summary())
    ctx.press("结束预览")
    ctx.close()


def open_air(ctx):
    """Open air with light, temperature and biome; covered columns; night pauses on light, day resumes."""
    ctx.begin("open_air")
    b, (x, y, z) = ctx.b, (90, Y, 0)
    pos = (x, y, z)
    ctx.pad(x, z, 3)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("露天观测试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    ctx.check("open sky at noon on plains is green", state.tone == "GOOD", state.summary())
    ctx.shot("open-air-ready-wide")
    ctx.press("构建实验空间")
    b.cmd(f"/fill {x - 2} {y + 8} {z - 2} {x + 2} {y + 8} {z + 2} minecraft:glass")
    ctx.lookout(pos, back=9, up=7)
    b.wait(30)
    state = ctx.table(pos)
    covered = state.line("site.covered")
    ctx.check("a glass roof over 25 columns is orange", state.tone == "WARN" and covered and covered[3][:1] == ["25"],
              state.summary())
    ctx.shot("open-air-preview-covered")
    b.cmd(f"/fill {x - 2} {y + 8} {z - 2} {x + 2} {y + 8} {z + 2} minecraft:air")
    b.wait(30)
    ctx.check("uncovered is green", ctx.table(pos).tone == "GOOD", ctx.table(pos).summary())
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.press("开始实验")
    ctx.close()
    b.cmd("/time set 18000")
    state = ctx.wait_table(pos, lambda s: s.status == "PAUSED", 120)
    ctx.check("midnight pauses on light", state.status == "PAUSED" and "light" in state.reason, state.summary())
    ctx.lookout(pos, back=7, up=3)
    ctx.shot("open-air-paused-night")
    b.cmd("/time set 6000")
    state = ctx.wait_table(pos, lambda s: s.status == "RUNNING", 120)
    ctx.check("noon resumes", state.status == "RUNNING", state.summary())
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 400)
    ctx.check("completed", state.message == "completed", state.summary())


CHICKEN = "{NoAI:1b,PersistenceRequired:1b,Invulnerable:1b}"


def animals(ctx):
    """Two chickens in the box."""
    ctx.begin("animals")
    b, (x, y, z) = ctx.b, (120, Y, 0)
    pos = (x, y, z)
    ctx.pad(x, z, 2)
    # Frosted Heart's cold kills an unsheltered chicken up here within seconds, so the test birds are invulnerable.
    b.cmd(f"/kill @e[type=minecraft:chicken,x={x - 3},y={y},z={z - 3},dx=7,dy=5,dz=7]",
          f"/setblock {x} {y} {z} frostedresearch:experiment_table",
          f"/summon minecraft:chicken {x + 1.5} {y} {z + 1.5} {CHICKEN}")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("动物观察试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    entity = state.line("site.entity")
    ctx.check("one chicken of two is orange", state.tone == "WARN" and entity and entity[3][1:3] == ["1", "2"],
              state.summary())
    ctx.shot("animals-one-chicken-wide")
    b.cmd(f"/summon minecraft:chicken {x - 1.5} {y} {z + 1.5} {CHICKEN}")
    b.wait(30)
    ctx.check("two chickens are green", ctx.table(pos).tone == "GOOD", ctx.table(pos).summary())
    ctx.press("开始实验")
    ctx.close()
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 300)
    ctx.check("completed", state.message == "completed", state.summary())
    b.cmd(f"/kill @e[type=minecraft:chicken,x={x - 3},y={y},z={z - 3},dx=7,dy=5,dz=7]")


def returns(ctx):
    """Locked benches refuse both ways; stop takes two clicks and uses up nothing; a finished run leaves the shears and
    puts the book on the paper's emptied bench."""
    ctx.begin("returns")
    b, (x, y, z) = ctx.b, (150, Y, 0)
    pos = (x, y, z)
    shears_at, paper_at = (x - 1, y, z + 2), (x, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("工具归还试验")
    ctx.press("选用这项实验")
    ctx.bench(shears_at, "minecraft:shears", 1)
    ctx.bench(paper_at, "minecraft:paper", 2)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    b.wait(20)
    state = ctx.table(pos)
    ctx.check("two benches: the shears stay, the paper is used up, the book takes the paper's bench",
              state.line("bench.need") and state.line("bench.need")[3][:1] == ["2"] and
              state.line("bench.material.returned")[1]
              and state.line("bench.material")[1] and state.line("bench.product.freed") is not None, state.summary())
    ctx.shot("returns-ready-wide")
    ctx.press("开始实验")
    state = ctx.table(pos)
    ctx.check("running with both benches held", state.status == "RUNNING" and len(state.holds()) == 2, state.summary())
    ctx.use_bench(paper_at)
    b.wait(5)
    ctx.shot("returns-locked-take", chat=True)
    paper = ctx.bench_state(paper_at)
    ctx.check("an empty hand cannot take a locked material",
              paper.item == "minecraft:paper" and paper.count == 2 and paper.lock == "SUPPLY", paper)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.press("停止")
    ctx.check("first stop click asks to confirm", ctx.button("确认停止") is not None,
              [e.get("title") for e in ctx.buttons()])
    ctx.check("still running after one click", ctx.table(pos).status == "RUNNING", None)
    ctx.shot("returns-stop-confirm")
    ctx.press("确认停止")
    state = ctx.table(pos)
    paper, shears = ctx.bench_state(paper_at), ctx.bench_state(shears_at)
    ctx.check("stopped: nothing used up, both benches free",
              state.status == "PREPARING" and paper.count == 2 and not paper.lock
              and shears.item == "minecraft:shears" and not shears.lock, (state.summary(), paper, shears))
    ctx.shot("returns-stopped-wide")
    ctx.press("开始实验")
    ctx.close()
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 600)
    paper, shears = ctx.bench_state(paper_at), ctx.bench_state(shears_at)
    ctx.check("completed: the book on the paper's bench, the shears where they were", state.message == "completed"
              and paper.item == "minecraft:book" and paper.count == 1 and shears.item == "minecraft:shears" and not paper.lock and not shears.lock,
              (state.summary(), paper, shears))
    ctx.use_bench(paper_at)
    held = ctx.held_item()
    ctx.check("an empty hand takes the book off its free bench",
              held == ("minecraft:book", 1) and not ctx.bench_state(paper_at).item, held)


def refund(ctx):
    """The research ends elsewhere while the run goes on: the benches unlock with the clay and the shears still on them."""
    ctx.begin("refund")
    b, (x, y, z) = ctx.b, (180, Y, 0)
    pos = (x, y, z)
    clay_at, shears_at = (x - 1, y, z + 2), (x, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.bench(clay_at, "minecraft:clay_ball", 1)
    ctx.bench(shears_at, "minecraft:shears", 1)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("外部取消试验")
    ctx.press("选用这项实验")
    b.wait(20)
    ctx.press("开始实验")
    ctx.close()
    b.wait(40)
    ctx.check("running", ctx.table(pos).status == "RUNNING", ctx.table(pos).summary())
    b.cmd(f"/knowledge research complete {NS}:refund")
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 100)
    clay, shears = ctx.bench_state(clay_at), ctx.bench_state(shears_at)
    ctx.check("ended elsewhere: nothing used up, both benches free",
              state.status == "IDLE" and clay.item == "minecraft:clay_ball"
              and shears.item == "minecraft:shears" and not clay.lock and not shears.lock,
              (state.summary(), clay, shears))
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.shot("refund-after-external-end")
    ctx.close()


def twr_prospecting(ctx):
    """The migrated TWR prospecting trial: 5×5×5 enclosed room, 16 stone and one ore on the floor, a prospector pick on
    a bench, which stays there after the trial."""
    if not ctx.args.twr:
        return
    ctx.begin("twr_prospecting")
    b, (x, y, z) = ctx.b, (210, Y, 0)
    pos = (x, y, z)
    pick_at = (x - 2, y, z)
    ctx.pad(x, z, 3)
    b.cmd(f"/fill {x - 3} {y} {z - 3} {x + 3} {y + 5} {z + 3} minecraft:stone_bricks",
          f"/fill {x - 2} {y} {z - 2} {x + 2} {y + 4} {z + 2} minecraft:air",
          f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:iron_ore",
          f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.bench(pick_at, "frostedheart:copper_pro_pick", 1)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    options = ctx.b.cui_get("options")
    ctx.check("prospecting trial offered at the table", "prospecting_trial" in options, options[:300])
    ctx.view("requirement=prospecting_trial")
    ctx.press("选用这项实验")
    b.wait(30)
    state = ctx.table(pos)
    ctx.check("room, stone floor, ore and the pick on its bench are all met", state.tone == "GOOD"
              and ctx.button("开始实验") is not None and ctx.button("开始实验").get("enabled", True), state.summary())
    ctx.shot("twr-prospecting-ready-wide")
    ctx.press("开始实验")
    ctx.close()
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 900)
    pick = ctx.bench_state(pick_at)
    ctx.check("completed: the pick stays on its bench",
              state.message == "completed" and pick.item == "frostedheart:copper_pro_pick"
              and not pick.lock, (state.summary(), pick))


def compact(ctx):
    """The folded layout: arrows and the counter, at the scale below which the list no longer fits beside the detail."""
    ctx.begin("compact")
    b = ctx.b
    scale = b.run(f"guiscale {ctx.args.folded_scale}")
    ctx.note(f"GUI {scale.get('gui')} at scale {scale.get('guiScale')}")
    pos = (60, Y, 0)
    b.cmd(f"/setblock {pos[0] + 1} {pos[1] + 5} {pos[2] - 1} minecraft:air")
    screen = ctx.open_table(pos, (pos[0] + 0.5, pos[1], pos[2] - 1.5))
    titles = [e.get("title") for e in ctx.buttons(screen)]
    ctx.check("compact layout has the arrows and the counter",
              "‹" in titles and "›" in titles and any(t and t.startswith("第") for t in titles), titles)
    b.wait(20)
    ctx.shot("compact-enclosed-leak")
    ctx.press("›", expect_enabled=None)
    b.wait(10)
    ctx.shot("compact-next-experiment")
    ctx.close()
    b.cmd(f"/setblock {pos[0] + 1} {pos[1] + 5} {pos[2] - 1} minecraft:stone_bricks")
    b.run(f"guiscale {ctx.args.restore_scale}")


# The journal at GUI scale 5 (512×288): its search field, the first research row and the "stage tasks" tab.
JOURNAL_SEARCH = (93, 62)
JOURNAL_FIRST_ROW = (95, 108)
JOURNAL_TASKS_TAB = (417, 57)


def journal(ctx):
    """The journal's experiment details: table status, materials, result and site needs, read at a drawing desk."""
    ctx.begin("journal")
    b = ctx.b
    b.run(f"guiscale {ctx.args.compact_scale}")
    x, y, z = 64, Y, 8
    ctx.close()
    b.cmd(f"/fill {x - 2} {FLOOR} {z - 3} {x + 2} {FLOOR} {z + 2} minecraft:stone", f"/tp @s {x + 0.5} {y} {z - 1.5}",
          "/item replace entity @s weapon.mainhand with frostedresearch:drawing_desk")
    b.run(f"lookat {x} {FLOOR} {z}")
    b.run("key key.mouse.right")
    b.wait(10)
    b.cmd("/item replace entity @s weapon.mainhand with minecraft:air")
    b.run(f"lookat {x} {y} {z}")
    b.run("key key.mouse.right")
    b.wait(30)
    ctx.press("研究", expect_enabled=None)
    b.click(*JOURNAL_SEARCH)
    b.run("type 封闭房间")
    b.wait(20)
    b.click(*JOURNAL_FIRST_ROW)
    b.wait(20)
    ctx.press("查看研究详情", expect_enabled=None)
    b.click(*JOURNAL_TASKS_TAB)
    b.wait(20)
    ctx.shot("journal-enclosed-tasks")
    ctx.close()
    b.run(f"guiscale {ctx.args.restore_scale}")


def previewing(ctx):
    return ctx.b.run("experiment-preview").get("active", False)


def start_preview(ctx, pos, title):
    """Opens the table, shows the experiment and presses its site button; the screen closes and the preview starts."""
    ctx.open_table(pos, (pos[0] + 0.5, pos[1], pos[2] - 1.5))
    ctx.view(title)
    ctx.press("构建实验空间")
    ctx.b.wait(10)
    return previewing(ctx)


PREVIEW_TABLE = (330, Y, 0)


def preview_end(ctx):
    """The preview ends when the player walks 48 blocks away, changes dimension, sneak-uses the table or waits 10 minutes."""
    ctx.begin("preview_end")
    b, (x, y, z) = ctx.b, PREVIEW_TABLE
    pos = (x, y, z)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    ctx.check("site button starts the preview", start_preview(ctx, pos, "预览与声音试验"), None)
    ctx.lookout(pos)
    b.wait(20)
    ctx.shot("preview-end-active")
    b.cmd(f"/tp @s {x + 60.5} {y + 5} {z + 0.5}")
    b.wait(20)
    ctx.check("walking 60 blocks away ends it", not previewing(ctx), b.run("experiment-preview"))
    ctx.lookout(pos)
    b.wait(20)
    ctx.check("and it stays ended on coming back", not previewing(ctx), None)
    ctx.shot("preview-end-after-leaving")

    ctx.check("preview again", start_preview(ctx, pos, "预览与声音试验"), None)
    b.cmd("/execute in minecraft:the_end run tp @s 0.5 100 0.5")
    b.wait(60)
    ctx.check("changing dimension ends it", not previewing(ctx), b.run("experiment-preview"))
    b.cmd(f"/execute in minecraft:overworld run tp @s {x + 0.5} {y + 5} {z - 7.5}")
    b.wait(60)
    ctx.check("and it stays ended back in the overworld", not previewing(ctx), None)

    ctx.check("preview a third time", start_preview(ctx, pos, "预览与声音试验"), None)
    b.cmd(f"/tp @s {x + 0.5} {y} {z - 1.5}", "/item replace entity @s weapon.mainhand with minecraft:air")
    b.run(f"lookat {x} {y} {z}")
    b.run("sneak on")
    b.run("key key.mouse.right")
    b.wait(10)
    b.run("sneak off")
    screen = b.run("state")["state"].get("screen")
    ctx.check("an empty-handed sneak-use ends it without opening the screen", not previewing(ctx) and not screen,
              {"preview": b.run("experiment-preview"), "screen": screen})

    if ctx.args.skip_timeout:
        ctx.note("10-minute timeout skipped (--skip-timeout)")
        return
    ctx.check("preview a fourth time", start_preview(ctx, pos, "预览与声音试验"), None)
    ctx.lookout(pos)
    b.wait(11000)
    ctx.check("still on just under 10 minutes", previewing(ctx), None)
    b.wait(1100)
    ctx.check("ended after 10 minutes without use", not previewing(ctx), b.run("experiment-preview"))
    ctx.shot("preview-end-after-timeout")


def english(ctx):
    """The English screen, HUD and label, at both GUI scales; the language is set back afterwards."""
    ctx.begin("english")
    b, (x, y, z) = ctx.b, PREVIEW_TABLE
    pos = (x, y, z)
    b.run(f"guiscale {ctx.args.restore_scale}")
    b.run("roads language en_us", timeout=600)
    try:
        b.run(f"guiscale {ctx.args.wide_scale}")
        ctx.open_table(pos, (x + 0.5, y, z - 1.5))
        b.wait(20)
        ctx.shot("en-table-wide")
        ctx.close()
        b.run(f"guiscale {ctx.args.folded_scale}")
        screen = ctx.open_table(pos, (x + 0.5, y, z - 1.5))
        b.wait(20)
        ctx.shot("en-table-compact")
        buttons = ctx.buttons(screen)
        ctx.note(f"English buttons: {[e.get('title') for e in buttons]}")
        # The site button is the leftmost one in the footer row, whatever the language calls it.
        footer = max(e["rect"][1] for e in buttons)
        site = min((e for e in buttons if e["rect"][1] == footer), key=lambda e: e["rect"][0])
        b.click(*center(site["rect"]))
        b.wait(10)
        ctx.check("the first footer button starts the preview", previewing(ctx), None)
        ctx.lookout(pos)
        b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:air")
        b.wait(30)
        ctx.shot("en-preview-hud-red")
        b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:stone")
        b.wait(30)
        ctx.shot("en-preview-hud-green")
        # The overlap experiment is wanted twice: one of its tables still shows the benches in English.
        table = OVERLAP_TABLES[0]
        b.run(f"guiscale {ctx.args.wide_scale}")
        ctx.open_table(table, (table[0] + 0.5, table[1], table[2] - 1.5))
        b.wait(20)
        ctx.shot("en-benches-wide")
        ctx.close()
    finally:
        # Switching the language saves options.txt: put the player's own scale back first.
        b.run(f"guiscale {ctx.args.restore_scale}")
        b.run("roads language zh_cn", timeout=600)
        b.run(f"guiscale {ctx.args.wide_scale}")


def sounds(ctx):
    """Sound subtitles for the ready chime, start, pause, resume and completion, on the preview table."""
    ctx.begin("sounds")
    b, (x, y, z) = ctx.b, PREVIEW_TABLE
    pos = (x, y, z)
    b.run("subtitles on")
    try:
        if not previewing(ctx):
            start_preview(ctx, pos, "预览与声音试验")
        ctx.lookout(pos)
        b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:air")
        b.wait(30)
        b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:stone")
        b.wait(12)
        ctx.shot("subtitle-ready")
        ctx.open_table(pos, (x + 0.5, y, z - 1.5))
        ctx.press("开始实验")
        ctx.close()
        # Subtitles last three seconds: shoot first, then walk to the lookout.
        ctx.shot("subtitle-start")
        ctx.lookout(pos)
        b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:air")
        b.wait(25)
        ctx.shot("subtitle-pause")
        ctx.check("broken floor paused it", ctx.table(pos).status == "PAUSED", ctx.table(pos).summary())
        b.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:stone")
        b.wait(25)
        ctx.shot("subtitle-resume")
        state = ctx.table(pos)
        ctx.check("mended floor resumed it", state.status == "RUNNING", state.summary())
        b.wait(max(0, state.number("duration") - state.number("progress")) + 10)
        ctx.shot("subtitle-complete")
        ctx.check("completed", ctx.table(pos).message == "completed", ctx.table(pos).summary())
    finally:
        b.run(f"subtitles {'on' if ctx.args.restore_subtitles else 'off'}")


def dropped(ctx, pos):
    """Item stacks lying within 3 blocks of a position."""
    x, y, z = pos
    stacks = []
    for reply in ctx.b.cmd(
            f"/execute positioned {x + 0.5} {y} {z + 0.5} as @e[type=minecraft:item,distance=..3] run data get entity @s Item"):
        item, count = re.search(r'\bid: "([^"]+)"', reply), re.search(r"\bCount: (\d+)b", reply)
        if item:
            stacks.append((item.group(1), int(count.group(1)) if count else 1))
    return stacks


def breakage(ctx):
    """Too much clay leaves no empty bench for the brick until one is set out; breaking the running table drops only
    the table and frees its benches with everything still on them."""
    ctx.begin("breakage")
    b, (x, y, z) = ctx.b, (360, Y, 0)
    pos = (x, y, z)
    clay_at, shears_at, empty_at = (x - 1, y, z + 2), (x, y, z + 2), (x + 1, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.bench(clay_at, "minecraft:clay_ball", 3)
    ctx.bench(shears_at, "minecraft:shears", 1)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("拆台试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    short = state.line("bench.product.short")
    ctx.check("three clay leave two on the bench, so the brick needs an empty bench", short is not None and not short[1]
              and state.line("bench.hint.overfull") is not None, state.summary())
    ctx.shot("breakage-overfull")
    ctx.bench(empty_at)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    b.wait(20)
    ctx.press("开始实验")
    ctx.close()
    state = ctx.table(pos)
    ctx.check("running with three benches held", state.status == "RUNNING" and len(state.holds()) == 3, state.summary())
    # Stand well back: a player within reach picks the drops up at once.
    ctx.lookout(pos, back=8, up=3)
    b.cmd(f"/kill @e[type=minecraft:item,x={x - 4},y={y - 2},z={z - 4},dx=8,dy=6,dz=8]",
          f"/setblock {x} {y} {z} minecraft:air destroy")
    b.wait(10)
    stacks = dropped(ctx, pos)
    clay, shears, empty = ctx.bench_state(clay_at), ctx.bench_state(shears_at), ctx.bench_state(empty_at)
    ctx.check("dropped: only the table", sorted(stacks) == [("frostedresearch:experiment_table", 1)], stacks)
    ctx.check("the benches are free with the clay and the shears on them",
              clay.count == 3 and shears.item == "minecraft:shears"
              and not clay.lock and not shears.lock and not empty.lock, (clay, shears, empty))
    ctx.shot("breakage-drops")


def twr_later_stages(ctx):
    """The pack's bellows and fluid-transport experiment tasks, copied into one-stage projects, run at a table."""
    if not ctx.args.twr:
        return
    ctx.begin("twr_later_stages")
    b = ctx.b
    for project, x, requirement in (
    ("mechanical_bellows", 390, "inspect_parts"), ("fluid_transport", 420, "test_fluid_transport")):
        y, z = Y, 0
        pos = (x, y, z)
        ctx.pad(x, z, 3)
        b.cmd(f"/fill {x - 3} {y} {z - 3} {x + 3} {y + 5} {z + 3} minecraft:stone_bricks",
              f"/fill {x - 2} {y} {z - 2} {x + 2} {y + 4} {z + 2} minecraft:air",
              f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
        if project == "mechanical_bellows":
            b.cmd(f"/setblock {x + 1} {y} {z + 1} minecraft:piston",
                  f"/setblock {x - 1} {y} {z + 1} charcoal_pit:bellows")
        else:
            # A water source boxed into a corner so it cannot spread, and a hand crank.
            b.cmd(f"/setblock {x + 1} {y} {z + 2} minecraft:stone_bricks",
                  f"/setblock {x + 2} {y} {z + 1} minecraft:stone_bricks",
                  f"/setblock {x + 2} {y} {z + 2} minecraft:water", f"/setblock {x - 1} {y} {z + 1} create:hand_crank")
        ctx.open_table(pos, (x + 0.5, y, z - 1.5))
        options = b.cui_get("options").split("Option[")[1:]
        index = next((i for i, text in enumerate(options) if f"requirement={requirement}" in text), -1)
        if not ctx.check(f"{project}: offered at the table", index >= 0, [text[:120] for text in options]):
            ctx.close()
            continue
        ctx.view(f"requirement={requirement}")
        ctx.press("选用这项实验")
        if project == "fluid_transport":
            # One kind per bench, on the north row so each can be reached from inside the room.
            ctx.bench((x - 2, y, z - 2), "create:copper_sheet", 3)
            ctx.bench((x - 1, y, z - 2), "minecraft:copper_ingot", 1)
            ctx.bench((x + 1, y, z - 2), "steampowered:bronze_cogwheel", 1)
            ctx.open_table(pos, (x + 0.5, y, z - 1.5))
        b.wait(30)
        state = ctx.table(pos)
        start = ctx.button("开始实验")
        ctx.check(f"{project}: room, blocks and materials all met",
                  state.tone == "GOOD" and start is not None and start.get("enabled", True),
                  state.summary())
        ctx.shot(f"twr-{project}-ready")
        if start is not None and start.get("enabled", True):
            ctx.press("开始实验")
        ctx.close()
        state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 300)
        ctx.check(f"{project}: completed", state.message == "completed", state.summary())


def not_owned(ctx):
    """Another team's table refuses to open and says it belongs to another team."""
    ctx.begin("not_owned")
    b, (x, y, z) = ctx.b, (450, Y, 0)
    pos = (x, y, z)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.close()
    # Hand the claimed table to a team id that is not this player's (one that no longer exists).
    b.cmd(f'/data merge block {x} {y} {z} {{fhowner:"00000000-0000-4000-8000-000000000001"}}')
    b.run("clearchat")
    b.cmd(f"/tp @s {x + 0.5} {y} {z - 1.5}")
    b.run(f"lookat {x} {y} {z}")
    b.run("key key.mouse.right")
    b.wait(10)
    screen = b.run("state")["state"].get("screen")
    said = " ".join(b.run("messages").get("messages", [])[-6:])
    ctx.check("another team's table stays shut and says so", not screen and "另一支队伍" in said,
              {"screen": screen, "messages": said[-200:]})
    ctx.shot("not-owned", chat=True)
    ctx.close()


# ---------------------------------------------------------------------------------------------------------------------
# Experiment benches


def bench_lines(state):
    return [f"{'+' if ok else '-'}{key}{args}" for key, ok, tier, args in state.lines() if tier == "BENCH"]


def benches_preview(ctx):
    """Every kind of bench in one preview: the kept shears, the paper, the bowl's empty bench, a spare one, one holding
    something nobody needs, a covered one and one outside the box, each drawn in its colour and labelled. Then the run
    locks the benches, refuses a put on the bowl's bench, and finishes with the book on the paper's bench."""
    ctx.begin("benches_preview")
    b, (x, y, z) = ctx.b, (480, Y, 0)
    pos = (x, y, z)
    shears_at, paper_at, bowl_at, spare_at, dirt_at = (x - 1, y, z + 2), (x, y, z + 2), (x + 1, y, z + 2), (
    x + 2, y, z + 2), (x - 2, y, z + 2)
    covered_at, outside_at = (x + 1, y, z + 1), (x, y, z + 3)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.bench(shears_at, "minecraft:shears", 1)
    ctx.bench(paper_at, "minecraft:paper", 2)
    ctx.bench(dirt_at, "minecraft:dirt", 5)
    for empty in (bowl_at, spare_at, covered_at, outside_at):
        ctx.bench(empty)
    b.cmd(f"/setblock {covered_at[0]} {y + 1} {covered_at[2]} minecraft:stone")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("额外空桌试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    lines = bench_lines(state)
    ctx.check("three benches asked for, one of them empty for a product", state.line("bench.need.extra") is not None
              and state.line("bench.need.extra")[3][:2] == ["3", "1"], lines)
    ctx.check("the shears stay, the paper is used up",
              state.line("bench.material.returned")[1] and state.line("bench.material")[1], lines)
    ctx.check("the book takes the paper's bench, the bowl an empty one", state.line("bench.product.freed") is not None
              and state.line("bench.product.empty") is not None, lines)
    ctx.check("the outside, covered and unneeded benches are pointed out",
              all(state.line(f"bench.hint.{hint}") is not None
                  and state.line(f"bench.hint.{hint}")[3][:1] == ["1"] for hint in ("outside", "blocked", "unused")),
              lines)
    ctx.shot("benches-screen-wide")
    ctx.press("构建实验空间")
    # From the south, where the benches stand, so every outline shows; then the crosshair on one bench for its label.
    ctx.lookout(pos, back=-7, up=4)
    b.wait(30)
    ctx.shot("benches-preview-roles")
    b.run(f"lookat {paper_at[0] + 0.5} {y + 0.97} {paper_at[2] + 0.5} exact")
    b.wait(10)
    ctx.shot("benches-preview-label")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.press("开始实验")
    state = ctx.table(pos)
    ctx.check("running with the shears, the paper and the bowl's bench held", state.status == "RUNNING"
              and sorted(role for _pos, role in state.holds()) == ["MATERIAL", "MATERIAL", "PRODUCT"], state.summary())
    ctx.check("the bowl's bench is locked for the product", ctx.bench_state(bowl_at).lock == "PRODUCT",
              ctx.bench_state(bowl_at))
    ctx.use_bench(bowl_at, "minecraft:dirt", 1)
    ctx.shot("benches-product-locked", chat=True)
    ctx.check("nothing goes on a bench kept for a product", not ctx.bench_state(bowl_at).item, ctx.bench_state(bowl_at))
    ctx.lookout(pos, back=-7, up=4)
    b.run(f"lookat {bowl_at[0] + 0.5} {y + 0.97} {bowl_at[2] + 0.5} exact")
    b.wait(10)
    ctx.shot("benches-preview-running")
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 400)
    paper, bowl, shears, spare = ctx.bench_state(paper_at), ctx.bench_state(bowl_at), ctx.bench_state(
        shears_at), ctx.bench_state(spare_at)
    ctx.check("completed: book on the paper's bench, bowl on its own, shears kept, the spare still empty",
              state.message == "completed" and paper.item == "minecraft:book" and bowl.item == "minecraft:bowl"
              and shears.item == "minecraft:shears" and not spare.item and not (paper.lock or bowl.lock or shears.lock),
              (state.summary(), paper, bowl, shears, spare))
    ctx.lookout(pos, back=4, up=2)
    ctx.shot("benches-products-landed")


def benches_split(ctx):
    """Twenty pearls stack by 16, so they take two benches; sneaking puts one, a second use tops up, another item is
    refused, and both benches are emptied at the end."""
    ctx.begin("benches_split")
    b, (x, y, z) = ctx.b, (510, Y, 0)
    pos = (x, y, z)
    first, second = (x - 1, y, z + 2), (x, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.bench(first, "minecraft:ender_pearl", 16)
    ctx.bench(second)
    ctx.use_bench(second, "minecraft:ender_pearl", 4, sneak=True)
    ctx.check("sneaking puts a single pearl", ctx.bench_state(second).count == 1, ctx.bench_state(second))
    ctx.use_bench(second, "minecraft:ender_pearl", 3)
    ctx.check("using it again with three more tops it up to four", ctx.bench_state(second).count == 4,
              ctx.bench_state(second))
    ctx.use_bench(second, "minecraft:dirt", 1)
    ctx.shot("benches-other-item", chat=True)
    ctx.check("another item is refused, never swapped", ctx.bench_state(second).item == "minecraft:ender_pearl"
              and ctx.bench_state(second).count == 4, ctx.bench_state(second))
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("分桌试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    ctx.check("two benches for twenty pearls, both met",
              state.line("bench.need")[3][:1] == ["2"] and state.line("bench.material")[1]
              and state.line("bench.material")[3][1:3] == ["20", "20"], bench_lines(state))
    ctx.shot("benches-split-ready")
    ctx.press("开始实验")
    ctx.close()
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 400)
    ctx.check("completed: both benches are emptied", state.message == "completed" and not ctx.bench_state(first).item
              and not ctx.bench_state(second).item, (state.summary(), ctx.bench_state(first), ctx.bench_state(second)))


def detail_row(ctx, offset):
    """A point on the detail list, offset pixels below its first row."""
    screen = ctx.b.screen()
    detail = next(e for e in elements(screen["cui"]) if e.get("type", "").endswith("$DetailView"))
    x, y, _w, _h = detail["rect"]
    return x + 40, y + 40 + offset


def benches_tag(ctx):
    """Tag materials: names and icons turn over each second, hovering lists every choice, and a tag whose members
    stack differently asks for a range of benches."""
    ctx.begin("benches_tag")
    b, (x, y, z) = ctx.b, (540, Y, 0)
    pos = (x, y, z)
    planks_at, books_at = (x - 1, y, z + 2), (x, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("标签材料试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    ctx.check("books stack differently, so two to three benches", state.line("bench.need") is not None
              and state.line("bench.need")[3][:1] == ["2–3"], bench_lines(state))
    first = ctx.view_text()
    b.wait(25)
    second = ctx.view_text()
    ctx.check("the tag names turn over from one second to the next", first != second, None)
    ctx.shot("benches-tag-cycle-a")
    b.wait(22)
    ctx.shot("benches-tag-cycle-b")
    # Rows: the base group (heading, floor, openness, gap: 4 × 11), the bench heading (11), then the planks row (18).
    b.move(*detail_row(ctx, 4 * 11 + 11 + 9))
    b.wait(10)
    ctx.shot("benches-tag-hover")
    ctx.bench(planks_at, "minecraft:spruce_planks", 4)
    ctx.bench(books_at, "minecraft:book", 2)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    b.wait(20)
    state = ctx.table(pos)
    ctx.check("any planks and any books count", all(line[1] for line in state.lines() if line[0] == "bench.material"),
              bench_lines(state))
    ctx.press("开始实验")
    ctx.close()
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 400)
    ctx.check("completed: the planks and the books are used up",
              state.message == "completed" and not ctx.bench_state(planks_at).item
              and not ctx.bench_state(books_at).item,
              (state.summary(), ctx.bench_state(planks_at), ctx.bench_state(books_at)))


def benches_products(ctx):
    """Several products: 64 bricks on the clay's emptied bench, the pot and the bowl on the empty benches, nearest first."""
    ctx.begin("benches_products")
    b, (x, y, z) = ctx.b, (570, Y, 0)
    pos = (x, y, z)
    clay_at, near_at, far_at = (x - 1, y, z + 2), (x, y, z + 2), (x + 1, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.bench(clay_at, "minecraft:clay_ball", 1)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("多种产物试验")
    ctx.press("选用这项实验")
    b.wait(20)
    state = ctx.table(pos)
    shorts = [line for line in state.lines() if line[0] == "bench.product.short"]
    ctx.check("with only the clay's bench the pot and the bowl have nowhere to go", len(shorts) == 2
              and state.line("bench.need.extra")[3][:2] == ["3", "2"], bench_lines(state))
    ctx.shot("benches-products-short")
    ctx.bench(near_at)
    ctx.bench(far_at)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    b.wait(20)
    ctx.press("开始实验")
    ctx.close()
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 400)
    clay, near, far = ctx.bench_state(clay_at), ctx.bench_state(near_at), ctx.bench_state(far_at)
    ctx.check("bricks on the clay's bench, the pot on the nearer bench, the bowl on the other",
              state.message == "completed"
              and clay.item == "minecraft:brick" and clay.count == 64 and near.item == "minecraft:flower_pot" and far.item == "minecraft:bowl",
              (state.summary(), clay, near, far))
    ctx.lookout(pos, back=4, up=2)
    ctx.shot("benches-products-done")


OVERLAP_TABLES = ((600, Y, 0), (604, Y, 0))


def overlap(ctx):
    """Two tables of one team whose 7×7 boxes overlap: both may prepare, the first to start takes the space, the other
    is told where and sees the purple box, and once the first stops the second may start."""
    ctx.begin("overlap")
    b = ctx.b
    first, second = OVERLAP_TABLES
    ctx.pad(602, 0, 5)
    b.cmd("/clear @s")
    for table, bench in ((first, (598, Y, 3)), (second, (606, Y, 3))):
        b.cmd(f"/setblock {table[0]} {table[1]} {table[2]} frostedresearch:experiment_table")
        ctx.bench(bench, "minecraft:clay_ball", 1)
    for table in (first, second):
        ctx.open_table(table, (table[0] + 0.5, Y, table[2] - 1.5))
        ctx.view("重叠试验")
        ctx.press("选用这项实验")
        b.wait(20)
    ctx.check("two preparing tables may overlap",
              all(ctx.table(t).line("site.occupied") is None for t in (first, second)),
              [ctx.table(t).summary() for t in (first, second)])
    ctx.open_table(first, (first[0] + 0.5, Y, first[2] - 1.5))
    ctx.press("开始实验")
    ctx.check("the first starts", ctx.table(first).status == "RUNNING", ctx.table(first).summary())
    ctx.open_table(second, (second[0] + 0.5, Y, second[2] - 1.5))
    b.wait(20)
    state = ctx.table(second)
    occupied = state.line("site.occupied")
    ctx.check("the second sees the space taken by the first", occupied is not None and not occupied[1]
              and occupied[3][:1] == [f"{first[0]}, {first[1]}, {first[2]}"] and state.tone == "BAD", state.summary())
    start = ctx.button("开始实验")
    ctx.check("and cannot start", start is not None and not start.get("enabled", True), start)
    ctx.shot("overlap-screen")
    ctx.press("构建实验空间")
    ctx.lookout(second, back=9, up=6)
    b.wait(30)
    ctx.shot("overlap-preview-purple")
    ctx.open_table(first, (first[0] + 0.5, Y, first[2] - 1.5))
    ctx.press("停止")
    ctx.press("确认停止")
    ctx.open_table(second, (second[0] + 0.5, Y, second[2] - 1.5))
    b.wait(20)
    ctx.press("开始实验")
    ctx.check("once the first stops the second starts", ctx.table(second).status == "RUNNING",
              ctx.table(second).summary())
    b.wait(20)
    ctx.check("and now the first waits", ctx.table(first).line("site.occupied") is not None, ctx.table(first).summary())
    ctx.close()


def inventory_count(ctx, item):
    total = 0
    for reply in ctx.b.cmd("/data get entity @s Inventory"):
        for stack in compounds(reply[reply.find("["):] if "[" in reply else ""):
            found, count = re.search(r'\bid: "([^"]+)"', stack), re.search(r"\bCount: (\d+)b", stack)
            if found and found.group(1) == item:
                total += int(count.group(1)) if count else 1
    return total


def legacy(ctx):
    """A table saved with slots, as written with /data: its items wait, come back to the next teammate once, and the
    table stops saving slots."""
    ctx.begin("legacy")
    b, (x, y, z) = ctx.b, (640, Y, 0)
    pos = (x, y, z)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table", "/clear @s")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.close()
    b.cmd(f'/data merge block {x} {y} {z} {{inventory:{{Items:[{{Slot:0b,id:"minecraft:clay_ball",Count:3b}}],Size:3}},'
          f'outputs:{{Items:[{{Slot:1b,id:"minecraft:glass_bottle",Count:2b}}],Size:4}}}}')
    state = ctx.table(pos)
    ctx.check("the old slots wait to be handed back",
              sorted(state.stacks("legacy_items")) == [("minecraft:clay_ball", 3), ("minecraft:glass_bottle", 2)]
              and "inventory:" not in state.raw, state.summary())
    b.run("clearchat")
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.close()
    ctx.shot("legacy-handed-back", chat=True)
    clay, bottles = inventory_count(ctx, "minecraft:clay_ball"), inventory_count(ctx, "minecraft:glass_bottle")
    ctx.check("opening the table hands them to the player", clay == 3 and bottles == 2, (clay, bottles))
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.close()
    ctx.check("only once",
              inventory_count(ctx, "minecraft:clay_ball") == 3 and not ctx.table(pos).stacks("legacy_items"),
              ctx.table(pos).summary())


def offline_record(ctx, pos):
    """The team's run on the table at pos, from /knowledge experiments list: (progress, duration, outcome, line) or None."""
    place = f"{pos[0]}, {pos[1]}, {pos[2]}"
    for reply in ctx.b.cmd("/knowledge experiments list"):
        if place not in reply:
            continue
        found = re.search(r"(\d+)/(\d+)", reply)
        outcome = next((word for word in ("SETTLE", "RELEASE") if reply.rstrip().endswith(word)), "")
        return (int(found.group(1)), int(found.group(2)), outcome, reply) if found else None
    return None


def chunk_unloaded(ctx, pos):
    """Commands only reach loaded chunks: no block data back means the chunk is unloaded."""
    return not any("{" in reply for reply in ctx.b.cmd(f"/data get block {pos[0]} {pos[1]} {pos[2]}"))


def offline(ctx):
    """A started run keeps time with its chunk unloaded, counts while nobody is there, and settles on the way back."""
    ctx.begin("offline")
    b, (x, y, z) = ctx.b, (3000, Y, 0)
    pos, bench = (x, y, z), (x, y, z + 2)
    ctx.pad(x, z, 2)
    b.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    ctx.bench(bench, "minecraft:clay_ball", 1)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("离开计时试验")
    ctx.press("选用这项实验")
    b.wait(20)
    ctx.press("开始实验")
    state = ctx.table(pos)
    ctx.check("running, the clay locked on its bench", state.status == "RUNNING" and ctx.bench_state(bench).lock == "SUPPLY",
              (state.summary(), ctx.bench_state(bench)))
    ctx.close()
    ctx.lookout(pos, back=4, up=2)
    b.wait(30)
    ctx.shot("offline-running-label")

    # 6000 blocks away: the site is far out of view, and the spawn chunks are at the origin.
    b.cmd(f"/tp @s {-x + 0.5} {Y + 4} 0.5")
    unloaded = False
    for _ in range(20):
        b.wait(20)
        if chunk_unloaded(ctx, pos):
            unloaded = True
            break
    ctx.check("the site's chunk unloads once the player is away", unloaded, None)
    first = offline_record(ctx, pos)
    b.wait(200)
    second = offline_record(ctx, pos)
    ctx.check("the run keeps time while its chunk stays unloaded",
              first and second and second[0] > first[0] and chunk_unloaded(ctx, pos), (first, second))
    record, waited = second, 0
    while record and record[2] != "SETTLE" and waited < 1600:
        b.wait(100)
        waited += 120
        record = offline_record(ctx, pos)
    ctx.check("the run finishes while the player is away", record and record[2] == "SETTLE" and chunk_unloaded(ctx, pos),
              record)
    messages = " ".join(b.run("messages").get("messages", [])[-20:])
    ctx.check("the team hears of the completion and where the table is",
              "实验完成" in messages and f"{x}, {y}, {z}" in messages, messages[-400:])
    ctx.shot("offline-completed-away-notice", chat=True)

    # Back at the table: the run settles as its chunk loads.
    b.cmd(f"/tp @s {x + 0.5} {y + 2} {z - 3.5}")
    b.wait(60)
    state = ctx.table(pos)
    brick = ctx.bench_state(bench)
    ctx.check("on return the clay is used up and the brick lies on the freed bench",
              brick.item == "minecraft:brick" and not brick.lock, brick)
    ctx.check("the table says the run finished while away",
              state.message == "completed_away" and state.status == "IDLE", state.summary())
    ctx.check("the run's record is gone once settled", offline_record(ctx, pos) is None, None)
    ctx.lookout(pos, back=4, up=2)
    b.wait(20)
    ctx.shot("offline-completed-away-label")


FLAT = [no_site, base_site, enclosed_room, open_air, animals, returns, refund, twr_prospecting, compact, journal,
        benches_preview, benches_split, benches_tag, benches_products, overlap, legacy,
        preview_end, english, sounds, breakage, twr_later_stages, not_owned, offline]


# ---------------------------------------------------------------------------------------------------------------------
# The institute world: a copy of a town save with a working research institute.


def town_positions(ctx):
    replies = ctx.b.cmd("/town blocks list")
    institutes = []
    for reply in replies:
        match = re.search(r"ResearchInstituteBuilding at BlockPos\{x=(-?\d+), y=(-?\d+), z=(-?\d+)\}", reply)
        if match:
            institutes.append(tuple(int(v) for v in match.groups()))
    return institutes, replies


def time_to(ctx, target):
    """Moves the clock forward to the next time of day `target`; /time set would reset the day count the town keeps."""
    replies = " ".join(ctx.b.cmd("/time query daytime"))
    match = re.search(r"(\d+)\s*$", replies.strip())
    now = int(match.group(1)) if match else 0
    ctx.b.cmd(f"/time add {(target - now) % 24000 or 24000}")


# The institute's notice board at GUI scale 5 (512×288): the Posts tab icon and a post card's pause/resume link.
POSTS_TAB = (27, 86)
POST_TOGGLE = (465, 118)


def open_institute(ctx, pos, tab=None):
    x, y, z = pos
    ctx.close()
    ctx.b.cmd(f"/tp @s {x + 0.5} {y} {z - 1.5}")
    ctx.b.run(f"lookat {x} {y} {z}")
    ctx.b.run("key key.mouse.right")
    ctx.b.wait(20)
    if tab:
        ctx.b.click(*tab)
        ctx.b.wait(20)


def institute_world(ctx, world, flag):
    """Opens a new copy of the town save with the research institute warmed and staffed; returns where the institute
    is, or None. `flag` names the option that picks the copy's name, for the message when it exists."""
    b = ctx.b
    source = ctx.args.institute
    if not (SAVES / source).exists():
        raise Failed(f"run/saves/{source} is missing")
    if (SAVES / world).exists() and not ctx.args.reuse:
        raise Failed(f"run/saves/{world} exists; pass {flag} with a new name")
    if b.run("state")["state"].get("inWorld"):
        ctx.close()
        b.run("disconnect", timeout=180)
    if not (SAVES / world).exists():
        shutil.copytree(SAVES / source, SAVES / world, ignore=shutil.ignore_patterns("session.lock"))
    install_packs(world, None)
    b.run(f"world {world}", timeout=900)
    b.cmd("/reload")
    b.wait(60)
    # The institute's board layout below is measured at scale 5.
    b.run(f"guiscale {ctx.args.compact_scale}")
    institutes, replies = town_positions(ctx)
    ctx.check("the town has a research institute", institutes, replies)
    if not institutes:
        return None
    ix, iy, iz = institutes[0]
    # Test world only: the copied save's institute is too cold to work, so a debug heat field warms it and one town
    # morning re-checks it and staffs it.
    b.cmd(f"/heat_adjust set {ix} {iy} {iz} 6 25")
    b.wait(100)
    b.cmd("/town tick")
    b.wait(40)
    return institutes[0]


def crewed(ctx):
    """The experiment post: staffed at once, researchers on site by day, paused from the institute and at night."""
    ctx.begin("crewed")
    b = ctx.b
    institute = institute_world(ctx, ctx.args.institute_world, "--institute-world")
    if institute is None:
        return
    ix, iy, iz = institute
    ok, replies = ctx.start_research(f"{NS}:crewed")
    ctx.check("research crewed started", ok, replies)
    sx, sz = ctx.args.site_offset
    x, y, z = ix + sx, iy + ctx.args.site_dy, iz + sz
    pos = (x, y, z)
    b.cmd(f"/fill {x - 5} {y - 1} {z - 5} {x + 5} {y - 1} {z + 5} minecraft:stone",
          f"/fill {x - 5} {y} {z - 5} {x + 5} {y + 6} {z + 5} minecraft:air",
          f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    # Mid-afternoon: the samples and pages below fit in the shift, and the three-minute run outlasts it (ends at 12500).
    time_to(ctx, 9000)
    ctx.open_table(pos, (x + 0.5, y, z - 1.5))
    ctx.view("多人实验试验")
    ctx.check("before selection the line says the institute will staff it", "researchers.pending" in ctx.view_text(),
              None)
    ctx.shot("crewed-unbound")
    ctx.press("选用这项实验")
    b.wait(30)
    state = ctx.table(pos)
    crew = next((line for line in state.lines() if line[0].startswith("researchers.")), None)
    ctx.check("posted and staffed at once: 2/2",
              crew and crew[0] == "researchers.on_post" and crew[3][:2] == ["2", "2"], state.summary())
    ctx.shot("crewed-selected")
    ctx.press("开始实验")
    ctx.close()
    ctx.lookout(pos, back=9, up=5)
    b.wait(80)
    ctx.shot("crewed-day-on-site")
    # Where the town simulation keeps the two researchers: every sample, both on site (state 5) and inside the 7×7 box.
    box_x, box_z = (x - 3, x + 4), (z - 3, z + 4)
    samples, outside = [], []
    for _ in range(12):
        citizens = b.run("roads status").get("roads", {}).get("serverCitizens", [])
        on_site = [c for c in citizens if c.get("state") == 5]
        samples.append(len(on_site))
        outside += [c for c in on_site if
                    not (box_x[0] <= c["x"] < box_x[1] and box_z[0] <= c["z"] < box_z[1] and y <= c["y"] < y + 5)]
        b.wait(40)
    ctx.check("both researchers on site in every sample, never outside the box",
              all(n == 2 for n in samples) and not outside,
              {"on_site_per_sample": samples, "outside": outside[:4]})
    ctx.check("running by day", ctx.table(pos).status == "RUNNING", ctx.table(pos).summary())
    # The institute: overview and Posts page while two researchers hold the post.
    open_institute(ctx, institute)
    ctx.shot("institute-overview-posted")
    b.click(*POSTS_TAB)
    b.wait(20)
    ctx.shot("institute-posts-on-post")
    b.click(*POST_TOGGLE)
    state = ctx.wait_table(pos, lambda s: s.status == "PAUSED", 80)
    ctx.check("pausing the post at the institute pauses the run",
              state.status == "PAUSED" and state.reason == "researchers.paused", state.summary())
    ctx.shot("institute-posts-paused")
    b.click(*POST_TOGGLE)
    state = ctx.wait_table(pos, lambda s: s.status == "RUNNING", 80)
    ctx.check("resuming the post resumes the run", state.status == "RUNNING", state.summary())
    ctx.close()
    b.run(f"guiscale {ctx.args.restore_scale}")
    b.run("roads language en_us", timeout=600)
    b.run(f"guiscale {ctx.args.compact_scale}")
    try:
        open_institute(ctx, institute)
        ctx.shot("en-institute-overview")
        b.click(*POSTS_TAB)
        b.wait(20)
        ctx.shot("en-institute-posts")
    finally:
        ctx.close()
        b.run(f"guiscale {ctx.args.restore_scale}")
        b.run("roads language zh_cn", timeout=600)
        b.run(f"guiscale {ctx.args.compact_scale}")
    # Evening: off shift, the researchers go home and the run waits.
    ctx.lookout(pos, back=9, up=5)
    time_to(ctx, 13000)
    state = ctx.wait_table(pos, lambda s: s.status == "PAUSED", 120)
    ctx.check("evening pauses the run off shift", state.status == "PAUSED" and state.reason == "researchers.off_shift",
              state.summary())
    b.wait(60)
    ctx.shot("crewed-evening-left")
    citizens = b.run("roads status").get("roads", {}).get("serverCitizens", [])
    ctx.check("off shift nobody is on site", not any(c.get("state") == 5 for c in citizens), citizens[:5])
    time_to(ctx, 2100)
    state = ctx.wait_table(pos, lambda s: s.status == "RUNNING", 120)
    ctx.check("next morning resumes", state.status == "RUNNING", state.summary())
    b.wait(60)
    ctx.shot("crewed-morning-back")
    state = ctx.wait_table(pos, lambda s: s.status != "RUNNING", 3000)
    ctx.check("completed", state.message == "completed", state.summary())
    open_institute(ctx, institute, POSTS_TAB)
    ctx.shot("institute-posts-after-completion")
    ctx.close()


def preparation_record(ctx, pos):
    """The team's preparation of the table at pos, from /knowledge experiments list: (done, total, pending, line) or None."""
    place = f"{pos[0]}, {pos[1]}, {pos[2]}"
    for reply in ctx.b.cmd("/knowledge experiments list"):
        if place not in reply or "PREPARING_SITE" not in reply:
            continue
        found, pending = re.search(r"(\d+)/(\d+)", reply), re.search(r"pending=(\d+)", reply)
        return (int(found.group(1)), int(found.group(2)), int(pending.group(1)) if pending else 0, reply) if found else None
    return None


def world_spawn(world):
    """The world spawn written in a save's level.dat: (x, y, z). /setworldspawn has no query form in 1.20.1."""
    import gzip
    import struct
    data = gzip.open(SAVES / world / "level.dat").read()
    found = []
    for key in (b"SpawnX", b"SpawnY", b"SpawnZ"):
        at = data.find(key)
        found.append(struct.unpack(">i", data[at + len(key):at + len(key) + 4])[0] if at >= 0 else 0)
    return tuple(found)


def block_is(ctx, pos, block):
    """Whether the block at pos is `block`, asked on the server."""
    replies = ctx.b.cmd(f"/execute if block {pos[0]} {pos[1]} {pos[2]} {block}")
    return any("passed" in reply.lower() or "通过" in reply for reply in replies)


def prepared(ctx):
    """Researchers prepare a room: the ask button, progress on the label and the screen, the work going on while the
    player is far away and the chunk unloaded, the stock put down on return, the tip, and the run starting there."""
    ctx.begin("prepared")
    b = ctx.b
    institute = institute_world(ctx, ctx.args.prepared_world, "--prepared-world")
    if institute is None:
        return
    ix, iy, iz = institute
    # Test world only: creative, so the 6000-block trip below cannot end in a fall or in water.
    b.cmd("/gamemode creative")
    ok, replies = ctx.start_research(f"{NS}:prepared")
    ctx.check("research prepared started", ok, replies)
    sx, sz = ctx.args.prepared_offset
    x, y, z = ix + sx, iy + ctx.args.site_dy, iz + sz
    pos = (x, y, z)
    # A room around the 5x5x5 box with its roof and three walls standing; the south wall is missing, and so are two
    # floor cells. Researchers fill the floor, build the south wall with a door, and bring a bench, the crafting table
    # and the clay.
    b.cmd(f"/tp @s {x + 0.5} {y + 8} {z + 0.5}")
    b.wait(30)
    b.cmd(f"/fill {x - 5} {y - 1} {z - 5} {x + 5} {y - 1} {z + 5} minecraft:stone",
          f"/fill {x - 5} {y} {z - 5} {x + 5} {y + 6} {z + 5} minecraft:air",
          f"/fill {x - 3} {y + 5} {z - 3} {x + 3} {y + 5} {z + 3} minecraft:stone",
          f"/fill {x - 3} {y} {z - 3} {x + 3} {y + 4} {z - 3} minecraft:stone",
          f"/fill {x - 3} {y} {z - 3} {x - 3} {y + 4} {z + 3} minecraft:stone",
          f"/fill {x + 3} {y} {z - 3} {x + 3} {y + 4} {z + 3} minecraft:stone",
          f"/setblock {x + 1} {y - 1} {z + 1} minecraft:air",
          f"/setblock {x - 2} {y - 1} {z} minecraft:air",
          f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    # The town warehouse gets the stock: plenty of cobblestone, a wooden door (and an iron one it must not use), a
    # bench, the crafting table and the clay.
    for item, count in (("minecraft:cobblestone", 64), ("minecraft:oak_door", 1), ("minecraft:iron_door", 2),
                        ("frostedresearch:experiment_bench", 1), ("minecraft:crafting_table", 1), ("minecraft:clay_ball", 2)):
        b.cmd(f"/item replace entity @s weapon.mainhand with {item} 1")
        said = " ".join(b.cmd(f"/town resources addItemOnHand {count}"))
        ctx.check(f"the warehouse takes {count} {item}", "Resource added" in said and "failed" not in said, said[-160:])
    b.cmd("/item replace entity @s weapon.mainhand with minecraft:air")
    # Morning: the whole preparation fits in the shift.
    time_to(ctx, 2500)
    # Standing south of the table puts the door in the south wall.
    ctx.open_table(pos, (x + 0.5, y, z + 1.5))
    ctx.view("研究员布置试验")
    ctx.press("选用这项实验")
    b.wait(30)
    ask = ctx.button("请研究所布置")
    ctx.check("the ask button is there and enabled with a researcher free on shift", ask is not None and ask.get("enabled", True), ask)
    ctx.shot("prepared-ask")
    ctx.press("请研究所布置")
    b.wait(30)
    state = ctx.table(pos)
    total = state.number("prep_total")
    ctx.check("researchers set out with the whole list", total >= 25 and state.message == "prepare.started",
              {"prep_total": total, "message": state.message})
    ctx.check("the third button now calls them off", ctx.button("取消布置") is not None, [e.get("title") for e in ctx.buttons()])
    ctx.shot("prepared-screen-preparing")
    ctx.close()
    # Watch from the south, outside the open wall.
    b.cmd(f"/setblock {x} {y + 3} {z + 9} minecraft:glass", f"/tp @s {x + 0.5} {y + 4} {z + 9.5}")
    b.run(f"lookat {x} {y + 1} {z}")
    b.wait(200)
    ctx.shot("prepared-building-label")
    record = preparation_record(ctx, pos)
    ctx.check("units are done one after another", record and record[0] >= 3, record)
    ctx.check("the first holes are filled", block_is(ctx, (x + 1, y - 1, z + 1), "minecraft:cobblestone")
              and block_is(ctx, (x - 2, y - 1, z), "minecraft:cobblestone"), None)
    # The institute's posts page names the table's preparation.
    open_institute(ctx, institute, POSTS_TAB)
    ctx.shot("prepared-institute-posts")
    ctx.close()

    # 6000 blocks away: the site's chunk unloads and the researchers go on taking stock. The town stands in the spawn
    # chunks, which stay loaded, so in this test copy the world spawn goes along for the trip and comes back after.
    spawn = world_spawn(ctx.args.prepared_world)
    b.cmd(f"/setworldspawn {x + 6000} {y + 30} {z}", f"/tp @s {x + 6000.5} {y + 30} {z + 0.5}")
    unloaded = False
    for _ in range(20):
        b.wait(20)
        if chunk_unloaded(ctx, pos):
            unloaded = True
            break
    ctx.check("the site's chunk unloads once the player is away", unloaded, None)
    record, waited = preparation_record(ctx, pos), 0
    while record and record[0] < record[1] and waited < 2400:
        b.wait(100)
        waited += 120
        record = preparation_record(ctx, pos)
    ctx.check("every unit is worked through while the chunk stays unloaded, the stock kept for later",
              record and record[0] == record[1] and record[2] > 0 and chunk_unloaded(ctx, pos), record)

    # Back: what was taken goes down, the tip arrives, and the room is ready.
    b.cmd(f"/setworldspawn {spawn[0]} {spawn[1]} {spawn[2]}", f"/tp @s {x + 0.5} {y + 4} {z + 9.5}")
    b.run(f"lookat {x} {y + 1} {z}")
    b.wait(60)
    ctx.shot("prepared-back-tip")
    ctx.check("on return the preparation is over", preparation_record(ctx, pos) is None, preparation_record(ctx, pos))
    ctx.check("the south wall stands and the door is hung", block_is(ctx, (x - 2, y + 2, z + 3), "minecraft:cobblestone")
              and block_is(ctx, (x, y, z + 3), "minecraft:oak_door") and block_is(ctx, (x, y + 1, z + 3), "minecraft:oak_door"), None)
    state = ctx.table(pos)
    failing = [line for line in state.lines() if not line[1]]
    ctx.check("the table finds the room ready", not failing and state.number("prep_total") == 0, state.summary())
    ctx.open_table(pos, (x + 0.5, y, z + 1.5))
    ctx.shot("prepared-ready-screen")
    ctx.press("开始实验")
    state = ctx.table(pos)
    ctx.check("the experiment starts in the prepared room", state.status == "RUNNING", state.summary())
    ctx.close()
    b.cmd(f"/tp @s {x + 0.5} {y + 4} {z + 9.5}")
    b.run(f"lookat {x} {y + 1} {z}")
    b.wait(20)
    ctx.shot("prepared-running")
    said = " ".join(b.cmd("/town resources list_items"))
    ctx.note("warehouse after: " + said[-400:])


SERVER_DIR = RUN / "server-test"


def offline_uuid(name):
    """The id an offline-mode server gives a player: a name-based (MD5) UUID of "OfflinePlayer:<name>"."""
    return str(uuid.UUID(bytes=hashlib.md5(f"OfflinePlayer:{name}".encode("utf-8")).digest(), version=3))


def prepare_server(args):
    """Writes the disposable server folder run/server-test and the server's new world under run/saves."""
    world = SAVES / args.server_world
    if world.exists() and not args.reuse:
        raise Failed(f"run/saves/{args.server_world} exists; pass --server-world with a new name")
    SERVER_DIR.mkdir(parents=True, exist_ok=True)
    # The owner accepted the Minecraft EULA for this development checkout in run/eula.txt; the test server reuses it.
    accepted = (RUN / "eula.txt").exists() and "eula=true" in (RUN / "eula.txt").read_text(encoding="utf-8")
    if not accepted:
        raise Failed("run/eula.txt does not accept the EULA; a dedicated server cannot start")
    (SERVER_DIR / "eula.txt").write_text("# Copied from run/eula.txt for the experiment table test server\neula=true\n",
                                         encoding="utf-8")
    (SERVER_DIR / "server.properties").write_text("\n".join([
        "# Experiment table multiplayer test server, written by Scripts/experiment_table_validation.py",
        "online-mode=false", "level-type=minecraft\\:flat",
        'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},'
        '{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}', "gamemode=creative",
        "force-gamemode=true", "difficulty=peaceful",
        "spawn-protection=0", "allow-flight=true", "spawn-monsters=false", "spawn-animals=false", "max-players=4",
        "pvp=false",
        "white-list=false", "enable-command-block=false", "view-distance=10", "simulation-distance=10",
        f"server-port={args.server_port}", f"level-name={args.server_world}", "motd=FrostedHeart experiment table test",
        ""]),
        encoding="utf-8")
    # The mods' configs (the legacy research catalogue config/fhresearches among them) and the KubeJS scripts that
    # register the items it names, as the client in run/ has them.
    for part in ("config", "kubejs"):
        if (SERVER_DIR / part).exists():
            shutil.rmtree(SERVER_DIR / part)
        shutil.copytree(RUN / part, SERVER_DIR / part, ignore=shutil.ignore_patterns(".DS_Store"))
    (SERVER_DIR / "ops.json").write_text(
        json.dumps([{"uuid": offline_uuid(name), "name": name, "level": 4, "bypassesPlayerLimit": False}
                    for name in ("Dev", "Dev2")], indent=2), encoding="utf-8")
    install_packs(args.server_world, None)
    print(f"prepared {SERVER_DIR.relative_to(ROOT)} and run/saves/{args.server_world}; start the server with\n"
          f"  ./gradlew runServer -I Scripts/dedicated_server_test.init.gradle -PserverWorld={args.server_world} -PserverPort={args.server_port}")


def joined(ctx, bridge, port):
    state = bridge.run("state")["state"]
    if state.get("inWorld") and state.get("server") == f"localhost:{port}":
        return
    if state.get("inWorld"):
        ctx.other(bridge).close()
        bridge.run("disconnect", timeout=180)
    bridge.run(f"connect localhost:{port}", timeout=900)


def messages_since(bridge, mark):
    return bridge.run("messages").get("messages", [])[mark:] if mark is not None else []


def message_count(bridge):
    return len(bridge.run("messages").get("messages", []))


def dedicated(ctx):
    """Two players on a dedicated server: another team's table, a shared table after teaming up, two viewers and two
    previews, notices by distance, a pause on temperature written by the server, and the completion notice."""
    if not ctx.args.second_agent:
        return
    ctx.begin("dedicated")
    one, two = ctx.b, Bridge(ctx.args.timeout, ctx.args.second_agent, "Dev2")
    me, mate = ctx, ctx.other(two)
    port = ctx.args.server_port
    joined(ctx, one, port)
    joined(ctx, two, port)
    one.run(f"guiscale {ctx.args.wide_scale}")
    two.run(f"guiscale {ctx.args.wide_scale}")
    enabled = " ".join(one.cmd("/datapack list enabled"))
    if "experiment-table" not in enabled:
        one.cmd("/reload")
        one.wait(60)
        enabled = " ".join(one.cmd("/datapack list enabled"))
    ctx.check("test datapack enabled on the server", "experiment-table" in enabled, enabled)
    one.cmd("/gamerule doDaylightCycle false", "/gamerule doWeatherCycle false", "/gamerule doMobSpawning false",
            "/weather clear",
            "/time set 6000", "/clear Dev", "/clear Dev2")
    ok, replies = ctx.start_research(f"{NS}:team")
    ctx.check("Dev started the team research", ok, replies)

    x, y, z = 0, Y, 0
    pos = (x, y, z)
    ctx.pad(x, z, 2)
    one.cmd(f"/setblock {x} {y} {z} frostedresearch:experiment_table")
    me.open_table(pos, (x + 0.5, y, z - 1.5))
    me.close()
    # Another team's table names whose it is.
    two.run("clearchat")
    two.cmd(f"/tp Dev2 {x + 1.5} {y} {z - 1.5}")
    two.run(f"lookat {x} {y} {z}")
    two.run("key key.mouse.right")
    two.wait(10)
    screen = two.run("state")["state"].get("screen")
    said = " ".join(two.run("messages").get("messages", [])[-5:])
    ctx.check("Dev2 (another team) cannot open Dev's table and is told whose it is",
              not screen and "属于 Dev 的队伍" in said,
              {"screen": screen, "messages": said[-200:]})
    mate.shot("other-team-table", chat=True)

    # Team up: Dev makes a party and invites Dev2, who joins.
    ctx.note("party: " + " ".join(one.cmd("/ftbteams party create exptest"))[-120:])
    ctx.note("invite: " + " ".join(one.cmd("/ftbteams party invite Dev2"))[-120:])
    # FTB Teams finds the party by its owner's name.
    ctx.note("join: " + " ".join(two.cmd("/ftbteams party join Dev"))[-160:])
    two.wait(20)
    try:
        mate.open_table(pos, (x + 1.5, y, z - 1.5))
        ctx.check("after joining the party Dev2 opens the table", True, None)
    except Failed as error:
        ctx.check("after joining the party Dev2 opens the table", False, str(error))
        return
    # Both look at the same table; Dev chooses and starts, Dev2's screen follows.
    me.open_table(pos, (x + 0.5, y, z - 1.5))
    me.view("多人协作试验")
    mate.view("多人协作试验")
    me.press("选用这项实验")
    two.wait(30)
    follow = mate.button("开始实验")
    ctx.check("Dev2's open screen follows Dev's choice (start button appears)", follow is not None,
              [e.get("title") for e in mate.buttons()])
    me.press("开始实验")
    two.wait(30)
    stop = mate.button("停止")
    ctx.check("Dev2's screen shows the run (stop is available)", stop is not None and stop.get("enabled", True), stop)
    me.shot("both-viewing")
    mate.shot("both-viewing")
    # Both preview the same table; Dev ends his, Dev2's stays.
    me.press("构建实验空间")
    mate.press("构建实验空间")
    ctx.check("both preview the site", previewing(me) and previewing(mate), None)
    one.cmd("/item replace entity Dev weapon.mainhand with minecraft:air")
    one.cmd(f"/tp Dev {x + 0.5} {y} {z - 1.5}")
    one.run(f"lookat {x} {y} {z}")
    one.run("sneak on")
    one.run("key key.mouse.right")
    one.wait(10)
    one.run("sneak off")
    ctx.check("Dev's sneak-use ends only his preview", not previewing(me) and previewing(mate), None)
    # Notices by distance: Dev2 goes 80 blocks away; a pause is told to Dev only, completion to the whole team.
    two.cmd(f"/setblock {x + 80} {y + 3} {z} minecraft:glass", f"/tp Dev2 {x + 80.5} {y + 4} {z + 0.5}")
    me.lookout(pos)
    mark_one, mark_two = message_count(one), message_count(two)
    one.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:air")
    state = me.wait_table(pos, lambda s: s.status == "PAUSED", 120)
    ctx.check("broken floor pauses the run", state.status == "PAUSED", state.summary())
    near, far = " ".join(messages_since(one, mark_one)), " ".join(messages_since(two, mark_two))
    ctx.check("the pause is told to Dev nearby, not to Dev2 80 blocks away",
              "实验暂停" in near and "实验暂停" not in far,
              {"near": near[-160:], "far": far[-160:]})
    one.cmd(f"/setblock {x + 1} {FLOOR} {z + 1} minecraft:stone")
    me.wait_table(pos, lambda s: s.status == "RUNNING", 120)
    # A temperature pause: the line is written on the server, which has no client unit setting.
    mark_one = message_count(one)
    one.cmd(f"/heat_adjust set {x} {y} {z} 6 90")
    state = me.wait_table(pos, lambda s: s.status == "PAUSED", 400)
    said = " ".join(messages_since(one, mark_one))
    ctx.check("heat pauses the run on temperature, told in °C",
              state.status == "PAUSED" and state.reason == "site.temperature"
              and "°C" in said, {"state": state.summary(), "messages": said[-200:]})
    me.shot("temperature-pause", chat=True)
    one.cmd(f"/heat_adjust remove {x} {y} {z}")
    state = me.wait_table(pos, lambda s: s.status == "RUNNING", 400)
    ctx.check("removing the heat resumes it", state.status == "RUNNING", state.summary())
    mark_two = message_count(two)
    state = me.wait_table(pos, lambda s: s.status != "RUNNING", 1400)
    ctx.check("completed", state.message == "completed", state.summary())
    two.wait(10)
    far = " ".join(messages_since(two, mark_two))
    ctx.check("the completion reaches Dev2 80 blocks away", "实验完成" in far, far[-200:])
    mate.shot("completion-far-away", chat=True)


INSTITUTE = [crewed, prepared, dedicated]


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    stamp = time.strftime("%m%d-%H%M")
    parser.add_argument("--world", default=f"exp-table-live-{stamp}", help="new flat test world under run/saves")
    parser.add_argument("--institute", default="institute-fresh", help="town save to copy for the institute scenario")
    parser.add_argument("--institute-world", default=f"exp-table-posts-{stamp}", help="name of that copy")
    parser.add_argument("--site-offset", type=lambda s: tuple(int(v) for v in s.split(",")), default=(-13, 3),
                        help="crewed site relative to the institute, x,z")
    parser.add_argument("--site-dy", type=int, default=0, help="crewed table height relative to the institute block")
    parser.add_argument("--prepared-world", default=f"exp-table-prepared-{stamp}",
                        help="name of the institute save copy for the prepared scenario")
    parser.add_argument("--prepared-offset", type=lambda s: tuple(int(v) for v in s.split(",")), default=(-13, 3),
                        help="prepared table position relative to the institute block, as x,z")
    parser.add_argument("--twr", help="The Winter Rescue pack folder (.minecraft) for the migrated projects")
    parser.add_argument("--only", help="comma-separated scenario names")
    parser.add_argument("--reuse", action="store_true", help="open the named worlds if this script made them earlier")
    parser.add_argument("--wide-scale", type=int, default=4)
    parser.add_argument("--compact-scale", type=int, default=5, help="GUI scale of the journal shots (512×288)")
    parser.add_argument("--folded-scale", type=int, default=6,
                        help="GUI scale at which the table folds its list (427×240)")
    parser.add_argument("--timeout", type=float, default=120)
    parser.add_argument("--keep-open", action="store_true", help="stay in the world at the end")
    parser.add_argument("--label", default="",
                        help="prefix for this run's screenshots and result file, to keep an earlier run")
    parser.add_argument("--skip-timeout", action="store_true", help="skip the 10-minute preview timeout check")
    parser.add_argument("--prepare-server", action="store_true",
                        help="write run/server-test and the server world, then exit")
    parser.add_argument("--server-world", default=f"exp-table-dedicated-{stamp}",
                        help="the dedicated server's world under run/saves")
    parser.add_argument("--server-port", type=int, default=25566)
    parser.add_argument("--second-agent",
                        help="bridge folder of a second client (e.g. run/agent2) for the dedicated scenario")
    args = parser.parse_args()
    args.restore_scale = gui_scale_setting()
    args.restore_subtitles = option_setting("showSubtitles") == "true"
    only = set(args.only.split(",")) if args.only else None

    if args.prepare_server:
        prepare_server(args)
        return 0
    OUT.mkdir(parents=True, exist_ok=True)
    ctx = Context(Bridge(args.timeout), args)
    ctx.results["world"] = args.world
    try:
        flat = [s for s in FLAT if only is None or s.__name__ in only]
        if flat:
            setup_flat(ctx)
            for scenario in flat:
                try:
                    scenario(ctx)
                except Failed as error:
                    ctx.check("scenario ran to the end", False, str(error))
                    ctx.close()
        for scenario in INSTITUTE:
            if only is None or scenario.__name__ in only:
                try:
                    scenario(ctx)
                except Failed as error:
                    ctx.check("scenario ran to the end", False, str(error))
    finally:
        ctx.b.run(f"guiscale {args.restore_scale}", check=False)
        ctx.b.run(f"subtitles {'on' if args.restore_subtitles else 'off'}", check=False)
        ctx.b.run("sneak off", check=False)
        if not args.keep_open:
            ctx.close()
            ctx.b.run("disconnect", timeout=180, check=False)
        ctx.results["finished"] = time.strftime("%Y-%m-%d %H:%M:%S")
        ctx.results["trace"] = ctx.b.trace[-200:]
        result = OUT / (f"result-{args.label}.json" if args.label else "result.json")
        result.write_text(json.dumps(ctx.results, ensure_ascii=False, indent=2, default=repr), encoding="utf-8")
    failed = [(name, c["check"]) for name, s in ctx.results["scenarios"].items() for c in s["checks"] if not c["ok"]]
    print(f"\n{sum(len(s['checks']) for s in ctx.results['scenarios'].values())} checks, {len(failed)} failed")
    for name, check in failed:
        print(f"  FAIL {name}: {check}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
