"""Run the full modpack as a test client that Scripts/agent_client.py can drive. See docs/agent-client.md.

    python3 Scripts/pack_client.py start     copy the pack, build this checkout's mod, start the game, wait until it answers
    python3 Scripts/pack_client.py sync      copy pack edits into the running client and load them
    python3 Scripts/pack_client.py status    whether it runs, where it is, and which other test clients run
    python3 Scripts/pack_client.py stop      quit the game

The game folder is run/pack of this checkout, a copy of a Prism instance: its mods, config, KubeJS scripts and quests, with
the instance's Frosted Heart jar replaced by this checkout's build and the agent bridge added. The instance is only read.
Test worlds stay in run/pack/saves. The client starts from Prism's downloaded files, offline as "Dev", without Prism.

The pack must match the mod: master goes with 1.20, research-261108 with codex/research-261108. The instance's working tree is
used as it is, uncommitted edits included. If it has another branch checked out, name the right one with --pack.
"""
import argparse
import hashlib
import io
import json
import os
import platform
import re
import shutil
import signal
import subprocess
import sys
import tarfile
import time
import uuid
import zipfile
from pathlib import Path

from agent_client import alive, brief, send

ROOT = Path(__file__).resolve().parent.parent
GAME = ROOT / "run" / "pack"
BRIDGE = GAME / "agent"
BUILT = ROOT / "build" / "pack-client"
LOG = GAME / "client.log"
LAST = GAME / "client.json"  # how and when the client was last started, and the pack files it got
USER = "Dev"

# Folders copied from the instance. A pack checkout given with --pack replaces the ones it contains.
FOLDERS = ("config", "kubejs", "defaultconfigs", "patchouli_books", "fancymenu_data", "ldlib", "CustomSkinLoader")
JUNK = {".DS_Store", ".git", ".idea", ".vscode"}
# Quiet, light and the same on every start, whatever the last test changed.
OPTIONS = {"soundCategory_master": "0.0", "renderDistance": "8", "simulationDistance": "6", "guiScale": "2", "fullscreen": "false",
           "pauseOnLostFocus": "false", "enableVsync": "false", "maxFps": "60"}
# How a running game loads a changed file; the first match counts. Everything else is only read at startup.
RELOAD = (("kubejs/assets/", ("resources",)),
          ("kubejs/data/", ("reload",)), ("kubejs/server_scripts/", ("reload",)),
          ("config/fhresearches/", ("reload",)), ("config/fhscenario/", ("reload",)),
          ("config/ftbquests/", tuple("command /ftbquests " + c for c in ("editing_mode true", "reload", "editing_mode false"))),
          ("kubejs/client_scripts/", ("command /kubejs reload client_scripts",)), ("config/fhtips/", ("command /tipClient reload",)),
          ("", ()))


# --- the copied game folder ---------------------------------------------------------------------------------------------

def find_instance(given):
    """The .minecraft folder of the Prism instance to copy."""
    given = given or os.environ.get("TWR_INSTANCE")
    if given:
        folder = Path(given).expanduser().resolve()
        for found in (folder, folder / ".minecraft", folder / "minecraft"):
            if (found / "mods").is_dir():
                return found
        sys.exit(f"{folder} is not a Prism instance: it has no mods folder")
    home = Path.home()
    roots = (home / "Library/Application Support/PrismLauncher", Path(os.environ.get("APPDATA", home)) / "PrismLauncher",
             home / ".local/share/PrismLauncher", home / ".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher")
    found = [d for root in roots if (root / "instances").is_dir() for i in (root / "instances").iterdir()
             for d in (i / ".minecraft", i / "minecraft") if (d / ".git").exists() and (d / "kubejs/data/the_winter_rescue").is_dir()]
    if not found:
        sys.exit("No Prism instance with a checkout of the modpack was found. Name its .minecraft folder with --instance or TWR_INSTANCE.")
    return max(found, key=lambda d: int(instance_settings(d).get("lastLaunchTime", 0)))


def instance_settings(instance):
    lines = (instance.parent / "instance.cfg").read_text(encoding="utf-8", errors="replace").splitlines()
    return dict(line.split("=", 1) for line in lines if "=" in line)


def tree(folder):
    """Every file below a folder, by its path relative to it."""
    files = {}
    for base, folders, names in os.walk(folder):
        folders[:] = [d for d in folders if d not in JUNK]
        for name in names:
            if name not in JUNK:
                path = Path(base, name)
                files[path.relative_to(folder).as_posix()] = path
    return files


def copy_file(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    target.unlink(missing_ok=True)
    if sys.platform == "darwin" and source.stat().st_size > 1 << 20:
        subprocess.run(["cp", "-cp", str(source), str(target)], check=True)  # shares the disk blocks until one side changes
    else:
        shutil.copy2(source, target)


def mirror(wanted, target):
    """Make a folder hold exactly the wanted files, comparing size and time. Returns how many changed."""
    extra = [old for name, old in tree(target).items() if name not in wanted]
    for old in extra:
        old.unlink()
    count = len(extra)
    for name, source in wanted.items():
        copy, now = target / name, source.stat()
        if not copy.is_file() or copy.stat().st_size != now.st_size or int(copy.stat().st_mtime) != int(now.st_mtime):
            copy_file(source, copy)
            count += 1
    return count


def pack_content(instance, pack):
    """The folder to take pack files from: the instance, another folder, or a branch of the instance's repository."""
    if not pack:
        return instance
    if Path(pack).expanduser().is_dir():
        return Path(pack).expanduser().resolve()
    git = ["git", "-C", str(instance)]
    listed = subprocess.run(git + ["ls-tree", "--name-only", pack], capture_output=True, text=True)
    if listed.returncode:
        sys.exit(f"--pack {pack}: neither a folder nor a branch of {instance}")
    names = [n for n in FOLDERS if n in listed.stdout.split("\n")]
    target = ROOT / "build" / "pack-content"
    shutil.rmtree(target, ignore_errors=True)
    data = subprocess.run(git + ["archive", "--format=tar", pack, *names], capture_output=True, check=True).stdout
    with tarfile.open(fileobj=io.BytesIO(data)) as tar:
        tar.extractall(target, **({"filter": "data"} if hasattr(tarfile, "data_filter") else {}))
    return target


def pack_files(instance, pack):
    """Every file the client takes from the pack, by its path in the game folder."""
    content = pack_content(instance, pack)
    files = {}
    for folder in FOLDERS:
        wanted = tree(instance / folder)
        if content != instance and (content / folder).is_dir():
            own = tree(content / folder)
            # A folder the pack versions, such as config/ftbquests, must not keep files of the instance's branch.
            tops = {n.split("/")[0] for n in own} if folder == "config" else {n.split("/")[0] for n in wanted}
            wanted = {n: p for n, p in wanted.items() if n.split("/")[0] not in tops} | own
        files |= {f"{folder}/{n}": p for n, p in wanted.items()}
    return files


def digests(files):
    """What the pack files contain. The game rewrites some of its copies, so sync compares the pack with this, not with run/pack."""
    return {name: hashlib.md5(path.read_bytes()).hexdigest() for name, path in files.items()}


def pack_mods(instance):
    """The instance's enabled mods, with the last build in place of its Frosted Heart jar."""
    mods = {p.name: p for p in (instance / "mods").glob("*.jar") if not p.name.startswith("frostedheart-")}
    return mods | {p.name: p for p in BUILT.glob("*.jar")}


def write_settings(instance):
    """The instance's settings with the test client's own on top."""
    source = instance / "options.txt"
    options = dict(line.split(":", 1) for line in source.read_text(encoding="utf-8").splitlines() if ":" in line) if source.is_file() else {}
    (GAME / "options.txt").write_text("".join(f"{k}:{v}\n" for k, v in (options | OPTIONS).items()), encoding="utf-8")
    forge = GAME / "config" / "fml.toml"
    if forge.is_file():  # Forge's loading window takes the keyboard from whatever the user is doing
        forge.write_text(re.sub(r"(?m)^earlyWindowControl\s*=.*$", "earlyWindowControl = false", forge.read_text(encoding="utf-8")), encoding="utf-8")


def describe(folder):
    """Branch and number of uncommitted files of a checkout, for the start message."""
    def git(*args):
        return subprocess.run(["git", "-C", str(folder), *args], capture_output=True, text=True).stdout.strip()
    branch = git("rev-parse", "--abbrev-ref", "HEAD")
    return f"{branch}, {len(git('status', '--porcelain').splitlines())} uncommitted" if branch else "no git checkout"


# --- starting Minecraft from Prism's files --------------------------------------------------------------------------------

def applies(library):
    """Prism's rules: a system matches as "<os>-<arch>", or as "<os>" alone on x86."""
    system = {"darwin": "osx", "win32": "windows"}.get(sys.platform, "linux")
    machine = {"aarch64": "arm64", "amd64": "x86_64"}.get(platform.machine().lower(), platform.machine().lower())
    names = {None, f"{system}-{machine}"} | ({system} if machine == "x86_64" else set())
    allowed = "rules" not in library
    for rule in library.get("rules", ()):
        if rule.get("os", {}).get("name") in names:
            allowed = rule["action"] == "allow"
    return allowed


def launch_command(instance, memory):
    prism = instance.parent.parent.parent
    libraries = prism / "libraries"

    def jar(name):
        group, artifact, version, *classifier = name.split(":")
        return libraries / group.replace(".", "/") / artifact / version / ("-".join([artifact, version, *classifier]) + ".jar")

    versions = {c["uid"]: c["version"] for c in json.loads((instance.parent / "mmc-pack.json").read_text(encoding="utf-8"))["components"]}
    meta = {uid: json.loads((prism / "meta" / uid / f"{version}.json").read_text(encoding="utf-8")) for uid, version in versions.items()}
    minecraft = jar(meta["net.minecraft"]["mainJar"]["name"])
    classpath = {}  # one version per library; Forge's come first and win
    for uid in ("net.minecraftforge", "net.minecraft", "org.lwjgl3"):
        for library in meta[uid]["libraries"]:
            if applies(library) and "ForgeWrapper" not in library["name"]:
                path = jar(library["name"])
                classpath.setdefault((path.parent.parent, "natives" in path.name and path.name), path)
    missing = [str(p) for p in [*classpath.values(), minecraft] if not p.is_file()]
    if missing:
        sys.exit("Prism has not downloaded these files; start the instance once in Prism:\n  " + "\n  ".join(missing))

    installer = jar(f"net.minecraftforge:forge:{versions['net.minecraft']}-{versions['net.minecraftforge']}:installer")
    with zipfile.ZipFile(installer) as z:
        forge = json.loads(z.read("version.json"))
    fill = {"${version_name}.jar": minecraft.name, "${library_directory}": str(libraries), "${classpath_separator}": os.pathsep}
    jvm = forge["arguments"]["jvm"]
    for key, value in fill.items():
        jvm = [a.replace(key, value) for a in jvm]
    settings = instance_settings(instance)
    java = settings.get("JavaPath") if settings.get("OverrideJavaLocation") == "true" else None
    if not java or not Path(java).is_file():
        java = str(Path(os.environ["JAVA_HOME"], "bin", "java")) if os.environ.get("JAVA_HOME") else "java"
    offline_id = uuid.UUID(bytes=hashlib.md5(f"OfflinePlayer:{USER}".encode()).digest(), version=3).hex
    return [java, *(["-XstartOnFirstThread"] if sys.platform == "darwin" else []), f"-Xmx{memory}", "-Dfile.encoding=UTF-8",
            "-Dfrostedheart.agentBridge=true", *jvm, "-cp", os.pathsep.join(map(str, [*classpath.values(), minecraft])),
            forge["mainClass"], *forge["arguments"]["game"], "--username", USER, "--uuid", offline_id, "--accessToken", "0",
            "--userType", "legacy", "--version", versions["net.minecraft"], "--versionType", "release", "--gameDir", str(GAME),
            "--assetsDir", str(prism / "assets"), "--assetIndex", meta["net.minecraft"]["assetIndex"]["id"],
            "--width", "1280", "--height", "720"]


# --- commands -------------------------------------------------------------------------------------------------------------

def running():
    """The process id of this checkout's client, or None."""
    pid = BRIDGE / "pid"
    number = int(pid.read_text()) if pid.is_file() else 0
    return number if number and alive(number) else None


def other_clients():
    """Other clients with the agent bridge, as lines of process id, memory in MB, running time and game folder."""
    if os.name == "nt":
        return []
    lines = []
    for line in subprocess.run(["ps", "-axo", "pid=,rss=,etime=,command="], capture_output=True, text=True).stdout.splitlines():
        if "-Dfrostedheart.agentBridge=true" in line and str(GAME) not in line:
            pid, rss, up, command = line.split(None, 3)
            folder = command.split("--gameDir ", 1)[1].split(" --")[0] if "--gameDir " in command else "a development run"
            lines.append(f"  {pid}  {int(rss) // 1024} MB  up {up}  {folder}")
    return lines


def last_start():
    return json.loads(LAST.read_text(encoding="utf-8")) if LAST.is_file() else {}


def crash_note():
    """What the crash report of the last run says, if it left one. Forge also writes one when a mod fails to load."""
    new = [p for p in (GAME / "crash-reports").glob("*.txt") if p.stat().st_mtime > last_start().get("time", 0)]
    if not new:
        return ""
    report = max(new, key=lambda p: p.stat().st_mtime)
    lines = [line.strip() for line in report.read_text(encoding="utf-8", errors="replace").splitlines()]
    causes = [line for line in lines if line.startswith(("Description:", "Failure message:", "Caused by:")) or line.split(":")[0].endswith(("Exception", "Error"))]
    return "\n  ".join([f"crash report {report}", *dict.fromkeys(causes[:8])])


def start(args):
    if running():
        sys.exit(f"Already running as process {running()}. Drive it, or stop it first.")
    instance = find_instance(args.instance)
    if not args.no_build:
        gradle = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
        command = [str(gradle), "packClientMods", "-I", str(ROOT / "Scripts" / "pack_client.init.gradle"), "-q"]
        if subprocess.run(command + (["--offline"] if args.offline else []), cwd=ROOT).returncode:
            sys.exit("The mod did not build.")
    if not list(BUILT.glob("*.jar")):
        sys.exit("Nothing is built yet; run start without --no-build.")
    files = pack_files(instance, args.pack)
    copied = mirror(pack_mods(instance), GAME / "mods")
    for folder in FOLDERS:
        copied += mirror({n[len(folder) + 1:]: p for n, p in files.items() if n.startswith(folder + "/")}, GAME / folder)
    write_settings(instance)
    shutil.rmtree(BRIDGE / "inbox", ignore_errors=True)
    shutil.rmtree(BRIDGE / "outbox", ignore_errors=True)
    BRIDGE.mkdir(parents=True, exist_ok=True)
    print(f"mod   {ROOT} ({describe(ROOT)})")
    print(f"pack  {args.pack or instance}" + ("" if args.pack else f" ({describe(instance)})") + f"; {copied} files copied")
    if other_clients():
        print("other test clients are running:", *other_clients(), sep="\n")

    began = time.time()
    LAST.write_text(json.dumps({"instance": str(instance), "pack": args.pack, "time": began, "files": digests(files)}), encoding="utf-8")
    detached = {"creationflags": 0x00000208} if os.name == "nt" else {"start_new_session": True}
    with open(LOG, "w", encoding="utf-8") as log:
        game = subprocess.Popen(launch_command(instance, args.memory), cwd=GAME, stdin=subprocess.DEVNULL, stdout=log, stderr=log, **detached)
    (BRIDGE / "pid").write_text(str(game.pid))
    # After a failed mod load the game stays open on an error screen and never answers.
    result = send(str(BRIDGE), "state", 600, failed=crash_note)
    if not result.get("ok"):
        if alive(game.pid):
            game.terminate()
        sys.exit(f"The game did not come up: {result.get('error')}\nlog {LOG}")
    print(f"ready after {time.time() - began:.0f} s as process {game.pid}; log {GAME / 'logs' / 'latest.log'}")
    print('next: python3 Scripts/agent_client.py --pack "newworld <name>"   (or "world <name>" for one in run/pack/saves)')


def sync(args):
    if not running():
        sys.exit("The client is not running. start copies the pack itself.")
    last = last_start()
    files = pack_files(find_instance(args.instance or last["instance"]), args.pack or last["pack"])
    now = digests(files)
    changed = [name for name in last["files"] | now if now.get(name) != last["files"].get(name)]
    for name in changed:
        if name in files:
            copy_file(files[name], GAME / name)
        else:
            (GAME / name).unlink(missing_ok=True)
    LAST.write_text(json.dumps(last | {"files": now}), encoding="utf-8")
    print(f"{len(changed)} files changed")
    steps = {}
    for name in changed:
        steps.setdefault(next(how for prefix, how in RELOAD if name.startswith(prefix)), []).append(name)
    in_world = send(str(BRIDGE), "state", 60).get("state", {}).get("inWorld")
    game_log = GAME / "logs" / "latest.log"
    seen = game_log.stat().st_size
    for how, names in steps.items():
        print(", ".join(names[:5]) + (f" and {len(names) - 5} more" if len(names) > 5 else ""))
        if not how:
            print("  needs a restart: stop, then start --no-build")
        elif how != ("resources",) and not in_world:
            print("  run in a world: " + " ".join(f'"{c}"' for c in how))
        else:
            for command in how:
                print("  " + brief(send(str(BRIDGE), command, 300)))
    # One wrong knowledge file keeps all of them from loading, and the game only says so in its log.
    with open(game_log, encoding="utf-8", errors="replace") as log:
        log.seek(seen)
        for line in log:
            if "Knowledge definitions: " in line:
                print("  refused: " + line.split("Knowledge definitions: ", 1)[1].strip())


def status(args):
    if running():
        reply = send(str(BRIDGE), "state", 30)
        print(f"running as process {running()}:", json.dumps(reply.get("state") or reply, ensure_ascii=False))
    else:
        print("not running", crash_note(), sep="\n" if crash_note() else "")
    worlds = sorted(p.name for p in (GAME / "saves").glob("*") if p.is_dir())
    print("worlds:", ", ".join(worlds) or "none")
    if other_clients():
        print("other test clients:", *other_clients(), sep="\n")


def stop(args):
    pid = running()
    if not pid:
        print("not running")
        return
    send(str(BRIDGE), "quit", 60)
    deadline = time.monotonic() + 60
    while alive(pid) and time.monotonic() < deadline:
        time.sleep(0.5)
    if alive(pid):
        os.kill(pid, signal.SIGTERM)
        print(f"process {pid} did not quit by itself and was ended; the open world may lack its last changes")
    else:
        print("stopped")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    for name, run in (("start", start), ("sync", sync), ("status", status), ("stop", stop)):
        sub = commands.add_parser(name)
        sub.set_defaults(run=run)
        if name in ("start", "sync"):
            sub.add_argument("--instance", help="the .minecraft folder to copy (default: TWR_INSTANCE, else the modpack checkout last launched "
                                                "in Prism; sync keeps the one start used)")
            sub.add_argument("--pack", help="take config, KubeJS and quests from this folder, or this branch of the instance's repository, "
                                            "instead of the instance's working tree (sync keeps what start used)")
        if name == "start":
            sub.add_argument("--no-build", action="store_true", help="reuse the last built mod, when only the pack changed")
            sub.add_argument("--offline", action="store_true", help="pass --offline to Gradle")
            sub.add_argument("--memory", default="5G", help="Java heap (default: 5G)")
    args = parser.parse_args()
    args.run(args)


if __name__ == "__main__":
    main()
