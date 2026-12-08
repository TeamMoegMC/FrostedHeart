"""Import a glTF export from the WoodTrim first-person Blockbench project.

Export as ASCII glTF, scale 1, embedded buffers and animations. Run from the repository
root with Python, NumPy and SciPy. This step only converts editor-authored transforms.
"""
import argparse
import base64
import json
from pathlib import Path

import numpy as np
from scipy.spatial.transform import Rotation, Slerp

ASSETS = Path('src/main/resources/assets/frostedheart/animations/handheld')
HANDS = ('fh_grip_main', 'fh_grip_support', 'fh_grip_left_main', 'fh_grip_left_support')
# The same art axes, mesh origin and art units used by export-woodtrim.js.
AXES = np.array([[0, 0, 1], [0, 1, 0], [-1, 0, 0]])
BASIS = np.eye(4)
BASIS[:3, :3] = AXES / 32
BASIS[:3, 3] = [.5, .4875, .646875]
REAR = np.array([.5, .483, .835])
ALIASES = {'ring_align': '圆环显示对齐', 'tail_align': '尾段显示对齐'}


class Scene:
    def __init__(self, path):
        self.doc = json.loads(path.read_bytes())
        self.nodes = self.doc['nodes']
        self.index = {n.get('name'): i for i, n in enumerate(self.nodes)}
        self.parents = {child: i for i, n in enumerate(self.nodes) for child in n.get('children', [])}
        self.buffer = base64.b64decode(self.doc['buffers'][0]['uri'].split(',', 1)[1])

    def array(self, index):
        accessor = self.doc['accessors'][index]
        view = self.doc['bufferViews'][accessor['bufferView']]
        width = {'SCALAR': 1, 'VEC3': 3, 'VEC4': 4}[accessor['type']]
        return np.frombuffer(self.buffer, dtype='<f4', count=accessor['count']*width,
                             offset=view.get('byteOffset', 0)+accessor.get('byteOffset', 0)).reshape(-1, width)

    def tracks(self, name):
        clip = next(a for a in self.doc['animations'] if a['name'] == 'animation.'+name)
        tracks = {}
        for channel in clip['channels']:
            sampler = clip['samplers'][channel['sampler']]
            times = self.array(sampler['input']).ravel().astype(float)
            values = self.array(sampler['output']).astype(float)
            path = channel['target']['path']
            if len(times) == 1:
                sample = lambda t, v=values[0]: v
            elif path == 'rotation':
                rotation = Slerp(times, Rotation.from_quat(values))
                sample = lambda t, r=rotation, ts=times: r(np.clip(t, ts[0], ts[-1])).as_quat()
            else:
                sample = lambda t, ts=times, vs=values: np.array([np.interp(t, ts, col) for col in vs.T])
            tracks[channel['target']['node'], path] = (times, sample)
        return tracks

    def world(self, i, tracks, t):
        def component(name, default):
            curve = tracks.get((i, name))
            return curve[1](t) if curve else self.nodes[i].get(name, default)
        local = np.eye(4)
        local[:3, 3] = component('translation', [0, 0, 0])
        local[:3, :3] = Rotation.from_quat(component('rotation', [0, 0, 0, 1])).as_matrix() @ np.diag(component('scale', [1, 1, 1]))
        return self.world(self.parents[i], tracks, t) @ local if i in self.parents else local


def hand_matrix(world):
    result = np.eye(4)
    result[:3, :3] = AXES @ world[:3, :3]
    result[:3, 3] = ((BASIS @ world)[:3, 3] - REAR) * 2.8
    return result


def row(t, mat):
    return [round(float(t), 6), *np.round(mat[:3].T.flatten(), 7).tolist()]


def compile_rigid_clip(scene, channels, node_names, bindings):
    keys = sorted({round(float(t), 6) for times, _ in channels.values() for t in times})
    duration = keys[-1]
    samples = sorted(set(keys) | {round(i / 60, 6) for i in range(1, int(duration * 60))})
    tracks = {}
    identity = row(0, np.eye(4))[1:]
    for name, index in node_names.items():
        inverse = np.linalg.inv(bindings[name])
        rows = [row(t, part_frame(scene, channels, t, name, index) @ inverse) for t in samples]
        if any(not np.allclose(r[1:], identity, atol=2e-6) for r in rows):
            # Keep the ends of constant spans. The runtime interpolates matrix samples.
            tracks[name] = [r for j, r in enumerate(rows)
                            if j in (0, len(rows) - 1) or not (rows[j - 1][1:] == r[1:] == rows[j + 1][1:])]
    return {'seconds': duration, 'tracks': tracks}


def part_frame(scene, tracks, time, name, index):
    world = scene.world(index, tracks, time)
    return hand_matrix(world) if name in HANDS else BASIS @ world


def compile_clip(scene, rig, view):
    cycle = scene.tracks('held_cycle')
    node_names = {name: scene.index[ALIASES.get(name, name)] for name in [*rig['parts'], *HANDS]
                  if ALIASES.get(name, name) in scene.index}
    bindings = {name: part_frame(scene, cycle, 0, name, index) for name, index in node_names.items()}
    # Both transient props are hidden in playable poses. Their full-size bind is the export pose.
    rest = scene.tracks('exterior_study')
    for name in ('fx_shell', 'refill_cartridge'):
        if name in node_names:
            bindings[name] = part_frame(scene, rest, 0, name, node_names[name])
    rig['handBind'] = {name: row(0, bindings[name]) for name in HANDS if name in bindings}
    cycle_nodes = {name: index for name, index in node_names.items() if name != 'refill_cartridge'}
    rig['clips']['held_cycle'] = compile_rigid_clip(scene, cycle, cycle_nodes, bindings)
    refill = scene.tracks('held_refill')
    refill_nodes = node_names
    if 'refill_cartridge' in node_names:
        refill_nodes = {name: index for name, index in node_names.items() if name != 'fx_shell'}
    rig['clips']['held_refill'] = compile_rigid_clip(scene, refill, refill_nodes, bindings)

    def view_track(channels):
        node = scene.index['fh_view']
        times = sorted({round(float(t), 6) for (i, _), (keys, _) in channels.items() if i == node for t in keys})
        def pose(t):
            matrix = scene.world(node, channels, t)
            yaw, pitch, roll = Rotation.from_matrix(matrix[:3, :3]).as_euler('YXZ', degrees=True)
            return np.r_[matrix[:3, 3] / 16, pitch, yaw, roll]
        base = pose(0)
        axes = ('x', 'y', 'z', 'pitch', 'yaw', 'roll')
        return np.round(base, 7).tolist(), [dict(t=t, **dict(zip(axes, np.round(pose(t)-base, 7)))) for t in times]

    rig['hipView'], view['aim'] = view_track(scene.tracks('fh_aim'))
    _, view['cycle_aim'] = view_track(scene.tracks('fh_cycle_aim'))
    _, refill_view = view_track(refill)
    if refill_view:
        view['refill'] = refill_view
    _, cycle_view = view_track(cycle)
    if cycle_view:
        # Preserve the existing sight blend while the editor supplies the root pose.
        accent = [(key['t'], key.get('accent', 0)) for key in view['cycle']]
        times, weights = zip(*accent)
        for key in cycle_view:
            key['accent'] = float(np.interp(key['t'], times, weights))
        view['cycle'] = cycle_view


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('gltf', type=Path)
    args = parser.parse_args()
    model, poses = ASSETS/'woodtrim.json', ASSETS/'woodtrim_view.json'
    rig, view = json.loads(model.read_bytes()), json.loads(poses.read_bytes())
    compile_clip(Scene(args.gltf), rig, view)
    model.write_text(json.dumps(rig, ensure_ascii=False, separators=(',', ':'))+'\n', encoding='utf8')
    text = poses.read_text(encoding='utf8')
    for name, following in [('aim', 'prepare'), ('cycle', 'refill'), ('refill', 'accepted')]:
        start = text.index(f'  "{name}":')
        end = text.index(f'  "{following}":', start)
        lines = ',\n'.join('    '+json.dumps(key) for key in view[name])
        block = f'  "{name}": [\n{lines}\n  ],\n'
        if name == 'cycle':
            aimed = ',\n'.join('    '+json.dumps(key) for key in view['cycle_aim'])
            block += f'  "cycle_aim": [\n{aimed}\n  ],\n'
        text = text[:start] + block + text[end:]
    poses.write_text(text, encoding='utf8')
