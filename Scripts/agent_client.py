"""Send commands to a dev client started with Scripts/dev_client_bridge.init.gradle.

Usage:
    python3 Scripts/agent_client.py [--dir run/agent] [--timeout SECONDS] "<command>" ["<command>" ...]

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
import sys
import time


def send(directory, command, timeout):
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
    while time.monotonic() < deadline:
        if os.path.exists(result_path):
            with open(result_path, encoding="utf-8") as f:
                result = json.load(f)
            os.remove(result_path)
            return result
        time.sleep(0.1)
    return {"id": job_id, "command": command, "ok": False,
            "error": f"no reply within {timeout}s (is the client running with the bridge?)"}


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dir", default=os.path.join("run", "agent"), help="bridge directory (default: run/agent)")
    parser.add_argument("--timeout", type=float, default=600, help="seconds to wait for each reply (default: 600)")
    parser.add_argument("commands", nargs="+")
    options = parser.parse_args()
    for command in options.commands:
        result = send(options.dir, command, options.timeout)
        print(json.dumps(result, ensure_ascii=False, indent=2))
        if not result.get("ok"):
            sys.exit(1)


if __name__ == "__main__":
    main()
