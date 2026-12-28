"""Send commands to a test client: a dev client started with Scripts/dev_client_bridge.init.gradle, or the full modpack
started with Scripts/pack_client.py. See docs/agent-client.md.

Usage:
    python3 Scripts/agent_client.py [--pack | --dir run/agent] [--brief] [--timeout SECONDS] "<command>" ["<command>" ...]

--pack drives the full modpack in run/pack. --brief prints one line per command instead of the full JSON.

Commands run one at a time, in order; the script prints each JSON result and stops at the first failure.
Commands may be queued before the client has finished starting. GUI coordinates are the scaled GUI
coordinates reported by 'screen' (multiply by guiScale for screenshot pixels).

A second client started with -PagentBridgeDir=agent2 -PagentUsername=Dev2 is driven with --dir run/agent2.

Apart from the bridge class, the client has the same mods and data as a plain ./gradlew runClient
(no GameTest resources), so a plain client can open the worlds it creates or opens.

    inspection                     read current input, held session and inspection HUD conditions
    state                          player, screen, position, looked-at block
    connect <host[:port]>          join a server from the title screen
    world <save folder>            open an existing singleplayer save
    newworld <folder> [flat|normal] [seed]   create a creative, peaceful world with cheats
    disconnect                     leave the world and return to the title screen
    command /<command>             run a command as the player; returns chat replies from the next second
    command <text>                 send a chat message
    messages                       recent chat and system messages
    look <yaw> <pitch>             set the view direction
    lookat <x> <y> <z> [exact]     look at the centre of a block, or with "exact" at that very point
    key <name>                     press a key: e, escape, key.mouse.right (use the looked-at block), ...
    keyedge <key> <press|release>   deliver a single keyboard edge to test a held gesture
    windowfocus <gain|lose>           deliver the Minecraft window focus callback in a test fixture
    mousebutton <button> <press|release>  deliver the normal Minecraft gameplay mouse callback
    mouseedge <button> <press|release|tap>  post an in-world Forge mouse edge without moving the cursor
    type <text>                    type text into the open screen
    click <x> <y> [left|right|middle]       click inside the open screen
    drag <x1> <y1> <x2> <y2> [left|right|middle]  press at x1,y1, drag to x2,y2 with the left button, release (sliders, reordering)
    scroll <x> <y> <delta>         scroll inside the open screen
    move <x> <y>                   move the in-game cursor (hover/tooltips) without moving the OS cursor
    screen                         describe the open screen: vanilla widgets, container slots, CUI element tree
    cui-open <width> <height>      open an empty fixed-size CUI screen (GUI units)
    cui-elements [selector]        direct children of the first match (default: CUI root)
    cui-query <selector>           all matching CUI elements at any depth; empty array if none
    cui-remove <selector>          remove matching element from its direct parent
    cui-add <JSON>                 construct/add child: selector, class, args, optional parameterTypes
    cui-get <JSON>                 read property/field: selector, field, optional direct
    cui-set <JSON>                 set property/field: selector, field, value, optional direct
    heldframes <1..240>            capture once per rendered client tick with matching held-view diagnostics
    screenshot [name]              save a PNG of the next frame and return its path
    guiscale <n>                   set the GUI scale (0 = auto) and report the scaled size; set it back before quitting
    clearchat                      clear the chat on screen (before a screenshot); 'messages' keeps its history
    experiment-preview             whether the experiment-site preview (HUD and outline) is active, and for which table
    sneak on|off                   hold or release the sneak key (a screen opening releases it)
    subtitles on|off               show or hide sound subtitles; set it back before quitting
    wait <ticks>                   wait for game ticks
    screenshot <name> <width>      the same, scaled down to a width in pixels; guiScale in the reply fits the saved picture
    hold <key> on|off|<ticks>      keep a key or mouse button down: walk, dig (key.mouse.left), sneak, shift-click. Give the key,
                                   or a control such as key.forward for whatever is bound to it; 'key' takes both too
    batch <lines>                  run one operator command per line at once; replies and failures are listed (singleplayer)
    nbt <x> <y> <z>                block state and block entity data on the server (singleplayer)
    tooltip [item]                 tooltip text of an item, else of the stack under the cursor, else of the held one
    dump recipes|items             write the recipes really in use, or every item's name in the current language, to a JSON file
    resources [language]           reload textures and language files, optionally in another language such as en_us
    reload                         /reload, but the reply comes when the new recipes, tags and scripts are in use (singleplayer)
    roads setup|populate|status    disposable town-road fixture / real residents / rendering observations
    roads motion <ticks> [label]   per-frame drawn resident positions to <gameDir>/agent/motion-<label>.csv
    roads hunting                 create a hunting sample in a disposable fixture
    roads temperature <celsius>   hold sample temperatures AFTER opening the menu; sync via TownSync
    roads language zh_cn|en_us     switch language and reload resources
    roads path ...                natural-world path timing (requires town-path-profile.init.gradle)
    quit                           close the client
"""
import argparse
import json
import os
import subprocess
import sys
import time

PACK = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "run", "pack", "agent")


def alive(pid):
    """Whether a process exists. Signal 0 would interrupt the console on Windows, so that system asks tasklist."""
    if os.name == "nt":
        return str(pid) in subprocess.run(["tasklist", "/NH", "/FI", f"PID eq {pid}"], capture_output=True, text=True).stdout.split()
    try:
        os.kill(pid, 0)
        # A child that has exited stays around until its parent asks for it.
        return os.waitpid(pid, os.WNOHANG)[0] == 0
    except ChildProcessError:
        return True
    except OSError:
        return False


def process(directory):
    """The client's process id, or None while it is still starting and after it has quit."""
    try:
        with open(os.path.join(directory, "pid"), encoding="utf-8") as f:
            return int(f.read())
    except (OSError, ValueError):
        return None


def send(directory, command, timeout, failed=None):
    """Run one command and return its reply. failed() may return a reason to stop waiting."""
    inbox = os.path.join(directory, "inbox")
    outbox = os.path.join(directory, "outbox")
    os.makedirs(inbox, exist_ok=True)
    os.makedirs(outbox, exist_ok=True)
    job_id = f"{time.time_ns():020d}"
    temp = os.path.join(inbox, job_id + ".tmp")
    with open(temp, "w", encoding="utf-8") as f:
        f.write(command)
    os.replace(temp, os.path.join(inbox, job_id + ".cmd"))
    result_path = os.path.join(outbox, job_id + ".json")
    deadline = time.monotonic() + timeout
    client = None
    while True:
        if os.path.exists(result_path):
            with open(result_path, encoding="utf-8") as f:
                result = json.load(f)
            os.remove(result_path)
            return result
        client = client or process(directory)
        gone = bool(client) and not alive(client) and not os.path.exists(result_path)
        if gone:
            reason = f"the client (process {client}) has exited"
        elif time.monotonic() > deadline:
            reason = f"no reply within {timeout}s (is the client running with the bridge?)"
        else:
            reason = failed and failed()
        if reason:
            queued = os.path.join(inbox, job_id + ".cmd")
            if os.path.exists(queued):
                os.remove(queued)  # or it would run in the next client
            return {"id": job_id, "command": command, "ok": gone and command.strip() == "quit", "error": reason}
        time.sleep(0.1)


def brief(result):
    """One line: what the command returned, then the screen, position and looked-at block."""
    state = result.get("state") if isinstance(result.get("state"), dict) else {}
    target = state.get("target") or {}
    where = [state.get("screen") or ("in world" if state.get("inWorld") else "no screen"), " ".join(map(str, state.get("pos", [])))]
    if target:
        where.append(" ".join([target.get("block") or target.get("entity"), *map(str, target.get("pos", []))]))
    if state.get("held"):
        where.append("held " + " ".join(state["held"]))
    out = {k: v for k, v in result.items() if k not in ("id", "state", "command", "ok")}
    return f"{'ok' if result.get('ok') else 'FAILED'} {result['command'].splitlines()[0]} | " + " | ".join(filter(None, where)) \
        + (" | " + json.dumps(out, ensure_ascii=False) if out else "")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dir", default=os.path.join("run", "agent"), help="bridge directory (default: run/agent)")
    parser.add_argument("--pack", action="store_const", dest="dir", const=PACK, default=argparse.SUPPRESS,
                        help="drive the full modpack started by Scripts/pack_client.py in this checkout")
    parser.add_argument("--brief", action="store_true", help="print one line per command")
    parser.add_argument("--timeout", type=float, default=600, help="seconds to wait for each reply (default: 600)")
    parser.add_argument("commands", nargs="+")
    options = parser.parse_args()
    if options.dir == PACK and not process(PACK):
        sys.exit("The full modpack is not running. Start it with: python3 Scripts/pack_client.py start")
    for command in options.commands:
        result = send(options.dir, command, options.timeout)
        print(brief(result) if options.brief else json.dumps(result, ensure_ascii=False, indent=2))
        if not result.get("ok"):
            sys.exit(1)


if __name__ == "__main__":
    main()
