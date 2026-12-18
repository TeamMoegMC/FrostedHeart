"""Exercise WoodTrim's normal export CLI in an isolated authoring directory."""
import argparse
import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
EXPORTER = ROOT / 'Scripts/import-woodtrim-first-person.py'
WEAPON = ROOT / 'art/weapons/bolt_action_rifle/weapon.json'


def files(folder):
    return {p.relative_to(folder): p.read_bytes() for p in folder.rglob('*') if p.is_file()}


def verify(gltf, marked_project, work):
    profile = work / 'weapon.json'
    project = work / 'model.bbmodel'
    shutil.copyfile(WEAPON, profile)
    shutil.copyfile(marked_project, project)
    generated = work / 'generated'
    args = [sys.executable, '-B', str(EXPORTER), str(gltf), '--marked-project', str(project),
            '--profile', str(profile), '--output', str(work / 'scratch')]

    def run(mode, expected=0):
        result = subprocess.run([*args, mode], cwd=work, capture_output=True, text=True)
        if result.returncode != expected:
            raise AssertionError(f'{mode} exited {result.returncode}\n{result.stdout}\n{result.stderr}')

    # The cold build has neither runtime JSON nor a source resource tree to read back.
    run('--publish')
    baseline = files(generated)
    assert baseline == files(WEAPON.parent / 'generated')
    display = generated / 'assets/frostedheart/firearms/displays/bolt_action_rifle.json'
    server = generated / 'data/frostedheart/firearms/models/bolt_action_rifle.json'
    display.write_bytes(b'invalid old display')
    server.unlink()
    obsolete = generated / 'obsolete.json'
    obsolete.write_bytes(b'{}')
    dirty = files(generated)
    run('--check', 1)
    assert files(generated) == dirty
    run('--publish')
    assert files(generated) == baseline and profile.read_bytes() == WEAPON.read_bytes()
    run('--check')

    # Moving one sound key in the editor must only move that clip's cue.
    source_doc = json.loads(project.read_bytes())
    original_display = json.loads(display.read_bytes())
    cycle = next(a for a in source_doc['animations'] if a['name'] == 'animation.cycle_magazine_loaded')
    key = next(k for k in cycle['animators']['effects']['keyframes'] if k['channel'] == 'sound')
    key['time'] += 0.01
    project.write_text(json.dumps(source_doc), encoding='utf8')
    run('--publish')
    expected = original_display['soundTracks']['cycle_magazine_loaded']
    next(k for k in expected if k['sound'] == key['data_points'][0]['effect'])['seconds'] = round(key['time'], 6)
    assert json.loads(display.read_bytes()) == original_display
    assert server.read_bytes() == baseline[server.relative_to(generated)]
    assert not any(k in json.loads(server.read_bytes()) for k in ('sounds', 'shotSound', 'cycleSound', 'refillSound'))
    shutil.copyfile(marked_project, project)
    # Edit only the source marker and one source parameter, then check both consumers.
    definition = json.loads(profile.read_bytes())
    definition['gameplay']['capacity'] = 7
    profile.write_text(json.dumps(definition), encoding='utf8')
    art = json.loads(project.read_bytes())
    bindings = definition['bindings']
    source = bindings['clips'][bindings['reload']['empty']['clip']]
    animation = next(a for a in art['animations'] if a['name'] == 'animation.' + source)
    marker = next(m for m in animation['markers'] if m['name'] == bindings['reloadMarkers']['contact'])
    marker['time'] += 0.1
    project.write_text(json.dumps(art), encoding='utf8')
    run('--publish')
    step = json.loads(display.read_bytes())['clips']['reload.empty.insert']
    rules = json.loads(server.read_bytes())
    old_step = json.loads(baseline[server.relative_to(generated)])['reloadCadence']['empty']
    assert step['markers'][0]['seconds'] == round(marker['time'], 6)
    assert rules['reloadCadence']['empty']['insertTicks'] == old_step['insertTicks'] + 2
    assert rules['capacity'] == 7
    # A magazine author can use a whole gesture without the loose-round timeline contract.
    del bindings['reload'], bindings['reloadMarkers']
    bindings['actions'] = {
        'reload.magazine.insert.empty': {'clip': source, 'markers': {'magazineInserted': marker['name']}},
        'cycle.feed': {'clip': source, 'markers': {'chambered': marker['name']}},
    }
    profile.write_text(json.dumps(definition), encoding='utf8')
    run('--publish')
    rules = json.loads(server.read_bytes())
    selected = json.loads(display.read_bytes())['clips']['reload.magazine.insert.empty']
    assert 'reloadCadence' not in rules
    assert rules['magazineTiming']['insert.empty']['magazineInserted'] == round(marker['time'] * 20)
    assert selected['markers'] == [{'event': 'magazineInserted', 'seconds': marker['time']}]
    assert rules['cycleTiming']['feed']['chambered'] == round(marker['time'] * 20)
    assert json.loads(display.read_bytes())['clips']['cycle.feed']['markers'] == [{'event': 'chambered', 'seconds': marker['time']}]
    print(f'{len(baseline)} resources reproduced. Cold build, check-only, repair and marker edits passed.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('gltf', type=Path)
    parser.add_argument('marked_project', type=Path)
    parser.add_argument('--work-dir', type=Path, help='parent for disposable test files')
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(dir=args.work_dir) as folder:
        verify(args.gltf.resolve(), args.marked_project, Path(folder).resolve())
