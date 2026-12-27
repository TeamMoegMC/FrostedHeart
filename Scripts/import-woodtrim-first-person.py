"""Import a glTF export from the WoodTrim first-person Blockbench project.

Export as ASCII glTF, scale 1, embedded buffers and animations. Run from the repository
root with Python, NumPy and SciPy. The annotated project and glTF must describe the same editor state.
"""
import argparse
import base64
import json
import shutil
import tempfile
from pathlib import Path

import numpy as np
from scipy.spatial.transform import Rotation, Slerp

DEFAULT_PROFILE = Path(__file__).resolve().parents[1] / 'art/weapons/bolt_action_rifle/weapon.json'


class ExportProfile:
    """Resolve one weapon's authoring bindings and package destinations."""

    def __init__(self, path):
        definition = json.loads(path.read_bytes())
        self.namespace, item = definition['weapon'].split(':', 1)
        self.bindings = definition['bindings']
        self.presentation = definition['presentation']
        self.gameplay = definition['gameplay']
        self.generated = path.parent / 'generated'
        self.assets = Path('assets') / self.namespace
        item_json = Path(f'{item}.json')
        self.display_file = self.assets / 'firearms/displays' / item_json
        self.server_file = Path('data') / self.namespace / 'firearms/models' / item_json
        self.item_file = self.assets / 'models/item' / item_json
        self.rig_file = self.asset_path(self.presentation['rig'])
        self.view_file = self.asset_path(self.presentation['view'])
        model = self.asset_path(self.presentation['model'])
        self.model_file = Path('models') / model.parent / f'{model.name}.json'
        self.texture_dir = Path('textures') / model.parent

    def asset_path(self, location):
        namespace, path = location.split(':', 1)
        if namespace != self.namespace:
            raise ValueError(f'{location}: generated assets must be in the {self.namespace} namespace')
        return Path(path)

    def location(self, path):
        return f'{self.namespace}:{path.as_posix()}'

    def clip_file(self, name):
        return self.rig_file.with_suffix('') / f'{name}.json'


class Scene:
    def __init__(self, path, profile):
        self.profile = profile
        self.bindings = profile.bindings
        first_person = profile.presentation['firstPerson']
        coordinates = self.bindings['coordinates']
        self.axes = np.asarray(coordinates['axes'], dtype=float)
        self.units_per_block = coordinates['unitsPerBlock']
        if (self.axes.shape != (3, 3) or not np.allclose(self.axes.T @ self.axes, np.eye(3))
                or np.linalg.det(self.axes) < 0 or not np.isfinite(self.units_per_block)
                or self.units_per_block <= 0):
            raise ValueError('coordinates require a right-handed orthonormal basis and positive unitsPerBlock')
        self.basis = np.eye(4)
        self.basis[:3, :3] = self.axes / self.units_per_block
        self.basis[:3, 3] = coordinates['origin']
        self.pivot = np.array(first_person['pivot'])
        self.scale = first_person['scale']
        self.hand_reference_scale = first_person['handReferenceScale']
        self.doc = json.loads(path.read_bytes())
        self.nodes = self.doc['nodes']
        self.index = {n.get('name'): i for i, n in enumerate(self.nodes)}
        self.animations = {a['name']: a for a in self.doc['animations']}
        self.parents = {child: i for i, n in enumerate(self.nodes) for child in n.get('children', [])}
        self.buffer = base64.b64decode(self.doc['buffers'][0]['uri'].split(',', 1)[1])

    def array(self, index):
        accessor = self.doc['accessors'][index]
        view = self.doc['bufferViews'][accessor['bufferView']]
        width = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[accessor['type']]
        dtype = {5123: '<u2', 5125: '<u4', 5126: '<f4'}[accessor['componentType']]
        return np.frombuffer(self.buffer, dtype=dtype, count=accessor['count']*width,
                             offset=view.get('byteOffset', 0)+accessor.get('byteOffset', 0)).reshape(-1, width)

    def tracks(self, name):
        clip = self.animations['animation.' + name]
        tracks = {}
        steps = {}
        for channel in clip['channels']:
            sampler = clip['samplers'][channel['sampler']]
            # Match the precision of serialized runtime key times, especially STEP edges.
            times = np.round(self.array(sampler['input']).ravel().astype(float), 6)
            values = self.array(sampler['output']).astype(float)
            path = channel['target']['path']
            mode = sampler.get('interpolation', 'LINEAR')
            if mode == 'CUBICSPLINE':
                incoming, poses, outgoing = values[0::3], values[1::3], values[2::3]
                def sample(t, ts=times, vs=poses, left=incoming, right=outgoing, is_rotation=path == 'rotation'):
                    if t <= ts[0]: value = vs[0]
                    elif t >= ts[-1]: value = vs[-1]
                    else:
                        i = np.searchsorted(ts, t, side='right') - 1
                        span = ts[i+1] - ts[i]
                        u = (t - ts[i]) / span
                        value = ((2*u**3-3*u*u+1)*vs[i] + (u**3-2*u*u+u)*span*right[i]
                                 + (-2*u**3+3*u*u)*vs[i+1] + (u**3-u*u)*span*left[i+1])
                    return value / np.linalg.norm(value) if is_rotation else value
            elif len(times) == 1:
                sample = lambda t, v=values[0]: v
            elif mode == 'STEP':
                sample = lambda t, ts=times, vs=values: vs[max(0, np.searchsorted(ts, t, side='right') - 1)]
            elif mode != 'LINEAR':
                raise ValueError(f'Unsupported glTF interpolation {mode!r} in {name}')
            elif path == 'rotation':
                rotation = Slerp(times, Rotation.from_quat(values))
                sample = lambda t, r=rotation, ts=times: r(np.clip(t, ts[0], ts[-1])).as_quat()
            else:
                sample = lambda t, ts=times, vs=values: np.array([np.interp(t, ts, col) for col in vs.T])
            target = channel['target']['node'], path
            tracks[target] = (times, sample)
            if mode == 'STEP' and len(times) > 1:
                steps[target] = times[1:]
        return tracks, steps

    def world(self, i, tracks, t, frozen=None):
        if i == frozen:
            # Bake in the gun's local axes. The whole authored root rotation belongs to the view.
            bind = np.eye(4)
            bind[:3, 3] = self.world(i, {}, 0)[:3, 3]
            return bind
        def component(name, default):
            curve = tracks.get((i, name))
            return curve[1](t) if curve else self.nodes[i].get(name, default)
        local = np.eye(4)
        local[:3, 3] = component('translation', [0, 0, 0])
        local[:3, :3] = Rotation.from_quat(component('rotation', [0, 0, 0, 1])).as_matrix() @ np.diag(component('scale', [1, 1, 1]))
        return self.world(self.parents[i], tracks, t, frozen) @ local if i in self.parents else local


def hand_matrix(scene, world):
    result = np.eye(4)
    result[:3, :3] = scene.axes @ world[:3, :3]
    result[:3, 3] = ((scene.basis @ world)[:3, 3] - scene.pivot) * scene.hand_reference_scale
    return result


def row(t, mat):
    return [round(float(t), 6), *np.round(mat[:3].T.flatten(), 7).tolist()]


def part_frame(scene, tracks, time, name, index, root):
    world = scene.world(index, tracks, time, root)
    return hand_matrix(scene, world) if name in scene.bindings['hands'] else scene.basis @ world


def eye_matrix(scene, project):
    """Convert world transforms to the static authoring eye, in held model units."""
    eye_name = scene.bindings['eye']
    eye, = [element for element in project['elements']
            if element['type'] == 'camera' and element['name'] == eye_name]
    if eye['uuid'] not in project['outliner'] or any(
            clip.get('animators', {}).get(eye['uuid'], {}).get('keyframes') for clip in project['animations']):
        raise ValueError(f'{eye_name} must be a static project-root camera')
    eye_to_world = Rotation.from_euler('ZYX', eye['rotation'][::-1], degrees=True).as_matrix()
    result = np.eye(4)
    result[:3, :3] = eye_to_world.T * (scene.scale / scene.units_per_block)
    result[:3, 3] = -result[:3, :3] @ eye['position']
    return result


def held_origin(scene, eye, root, tracks, time):
    """Place the frozen item-space mesh in the animated root and project from the editor eye."""
    mesh = scene.basis.copy()
    mesh[:3, :3] *= scene.scale
    mesh[:3, 3] = (mesh[:3, 3] - scene.pivot) * scene.scale
    pose = eye @ scene.world(root, tracks, time) @ np.linalg.solve(scene.world(root, {}, 0, root), np.linalg.inv(mesh))
    yaw, pitch, roll = Rotation.from_matrix(pose[:3, :3]).as_euler('YXZ', degrees=True)
    return np.r_[pose[:3, 3], pitch, yaw, roll]


def inherited_steps(scene, steps, node, root):
    result = set()
    while node is not None and node != root:
        for path in ('translation', 'rotation', 'scale'):
            result.update(steps.get((node, path), ()))
        if node not in scene.parents:
            break
        node = scene.parents[node]
    return result


def sample_times(scene, tracks, node, root, duration):
    """Sample a node and its moving ancestors, independently of unrelated prop keys."""
    times = {0, duration, *(round(i / 60, 6) for i in range(1, int(duration * 60)))}
    while node is not None and node != root:
        for path in ('translation', 'rotation', 'scale'):
            curve = tracks.get((node, path))
            if curve:
                times.update(float(t) for t in curve[0] if t <= duration)
        node = scene.parents.get(node)
    return sorted(times)


def sampled_track(samples, frame, edges):
    """Bake rigid poses, embedding the left limit of any discontinuity at its exact key."""
    rows = [row(t, frame(t)) for t in samples]
    identity = row(0, np.eye(4))[1:]
    left = {i: row(t, frame(np.nextafter(t, -np.inf)))[1:]
            for i, t in enumerate(samples) if t in edges}
    left = {i: value for i, value in left.items() if value != rows[i][1:]}
    if not left and all(np.allclose(r[1:], identity, rtol=0, atol=2e-6) for r in rows):
        return None
    result = []
    for i, key in enumerate(rows):
        if i == 0 or i == len(rows) - 1 or i in left or i + 1 in left or not (
                rows[i - 1][1:] == key[1:] == rows[i + 1][1:]):
            result.append(key + left.get(i, []))
    return result


def obj_coordinates(tables):
    """Emit each distinct OBJ position, normal and UV in index order."""
    return [prefix + ' ' + ' '.join(f'{x:.7f}' for x in value)
            for prefix, values in tables.items() for value in values]


def write_meshes(scene, root, nodes, rest, out):
    """Bake each mesh once in the same coordinate frame used by its animation bind pose."""
    profile = scene.profile
    model_dir = out / profile.model_file.parent
    texture_dir = out / profile.texture_dir
    hands = scene.bindings['hands']
    prop_textures = scene.bindings['props']
    body_texture = scene.bindings['bodyTexture']
    model_dir.mkdir(parents=True, exist_ok=True)
    texture_dir.mkdir(parents=True, exist_ok=True)
    meshes = {name: [] for name in nodes if name not in hands}
    by_index = {nodes[name]: name for name in meshes}
    wrists = {nodes[name] for name in hands}
    for index, element in enumerate(scene.nodes):
        if 'mesh' not in element:
            continue
        parent = index
        while parent not in by_index and parent not in wrists and parent in scene.parents:
            parent = scene.parents[parent]
        if parent in by_index:
            meshes[by_index[parent]].append((index, element['mesh']))
    obj_path = profile.model_file.with_suffix('.obj')
    mtl_path = obj_path.with_suffix('.mtl')
    coordinates = {'v': {}, 'vn': {}, 'vt': {}}
    groups, prop_meshes, props = {}, {}, {}
    material_images = {}
    for name, entries in meshes.items():
        target = prop_textures.get(name, body_texture)
        is_prop = name in prop_textures
        faces = []
        textures = set()
        for index, mesh in entries:
            bake = scene.basis @ scene.world(index, {} if is_prop else rest, 0, root)
            for primitive in scene.doc['meshes'][mesh]['primitives']:
                material = scene.doc['materials'][primitive['material']]
                texture_idx = material['pbrMetallicRoughness']['baseColorTexture']['index']
                textures.add(scene.doc['textures'][texture_idx]['source'])
                attributes = primitive['attributes']
                points = scene.array(attributes['POSITION']) @ bake[:3, :3].T + bake[:3, 3]
                normals = scene.array(attributes['NORMAL']) @ np.linalg.inv(bake[:3, :3])
                normals /= np.linalg.norm(normals, axis=1, keepdims=True)
                uv = scene.array(attributes['TEXCOORD_0']).copy()
                uv[:, 1] = 1 - uv[:, 1]
                def index_values(prefix, values):
                    table = coordinates[prefix]
                    return [table.setdefault(tuple(np.round(value, 7)), len(table) + 1) for value in values]
                vertices = index_values('v', points)
                normals = index_values('vn', normals)
                uvs = index_values('vt', uv)
                for tri in scene.array(primitive['indices']).reshape(-1, 3):
                    faces.append('f ' + ' '.join(f'{vertices[i]}/{uvs[i]}/{normals[i]}' for i in tri))
        if not faces:
            raise ValueError(f'{profile.model_file}: {name} ({scene.bindings["parts"][name]}) has no mesh faces')
        if len(textures) != 1:
            raise ValueError(f'{name}: expected one texture for its OBJ material')
        image_index = textures.pop()
        if target in material_images and material_images[target] != image_index:
            raise ValueError(f'{name}: parts sharing {target} must use the same texture')
        if target not in material_images:
            material_images[target] = image_index
            image = scene.doc['images'][image_index]['uri']
            (texture_dir / f'{target}.png').write_bytes(base64.b64decode(image.split(',', 1)[1]))
        if is_prop:
            if name == profile.model_file.stem:
                raise ValueError(f'{name}: prop and assembly resolve to the same model path {profile.model_file}')
            # Mesh indices are global. Matching material and face tuples identify a reusable prop.
            group = prop_meshes.setdefault((target, tuple(faces)), name)
            props[name] = {'model': profile.location(profile.model_file.parent.relative_to('models') / group)}
            if group != name:
                continue
        groups[name] = (target, faces)

    materials = []
    for target in material_images:
        texture = profile.location(profile.texture_dir.relative_to('textures') / target)
        materials.extend((f'newmtl {target}', 'Kd 1 1 1', f'map_Kd {texture}'))
    (out / mtl_path).write_text('\n'.join(materials) + '\n', encoding='utf8', newline='\n')
    lines = [f'mtllib {mtl_path.name}', *obj_coordinates(coordinates)]
    children = {}
    for name, (target, faces) in groups.items():
        lines.extend((f'g {name}', f'usemtl {target}'))
        lines.extend(faces)
        texture = profile.location(profile.texture_dir.relative_to('textures') / target)
        model = {'loader': 'forge:obj', 'model': profile.location(obj_path),
                 'automatic_culling': False, 'flip_v': True, 'textures': {'particle': texture},
                 'visibility': {group: group == name for group in groups}}
        if name in prop_textures:
            write_json(model_dir / f'{name}.json', model)
        else:
            children[name] = model
    (out / obj_path).write_text('\n'.join(lines) + '\n', encoding='utf8', newline='\n')
    particle = profile.location(profile.texture_dir.relative_to('textures') / body_texture)
    write_json(out / profile.model_file, {'loader': 'forge:composite',
               'textures': {'particle': particle}, 'children': children})
    return props


def root_keys(scene, eye, root, tracks, steps, samples, duration, hip):
    """Bake the common root and keep the left limit at an authored jump."""
    poses = np.array([held_origin(scene, eye, root, tracks, t) - hip for t in samples])
    poses[:, 3:] = np.rad2deg(np.unwrap(np.deg2rad(poses[:, 3:]), axis=0))
    poses = np.round(poses, 7)
    edges = inherited_steps(scene, steps, root, None)
    names = ('x', 'y', 'z', 'pitch', 'yaw', 'roll')
    keys = []
    for i, (time, pose) in enumerate(zip(samples, poses)):
        before = None
        if i and time in edges:
            before = held_origin(scene, eye, root, tracks, np.nextafter(time, -np.inf)) - hip
            before[3:] += 360 * np.round((poses[i - 1, 3:] - before[3:]) / 360)
            before = np.round(before, 7)
            if np.array_equal(before, pose):
                before = None
        if i and i < len(samples) - 1 and before is None and samples[i + 1] not in edges:
            if np.array_equal(poses[i - 1], pose) and np.array_equal(pose, poses[i + 1]):
                continue
        key = dict(t=round(time / duration, 7), **dict(zip(names, pose.tolist())))
        if before is not None:
            key['before'] = dict(zip(names, before.tolist()))
        keys.append(key)
    return keys


def compile_clips(scene, nodes, rig, root, rest, eye, native, aim_overlay):
    """Build every held clip from a common binding and the native source timeline."""
    hands = scene.bindings['hands']
    props = scene.bindings['props']
    if isinstance(aim_overlay, list):
        aim_overlay = dict.fromkeys(aim_overlay)
    hip = held_origin(scene, eye, root, rest, 0)
    rig['hipView'] = np.round(hip, 7).tolist()
    binds = {name: part_frame(scene, {} if name in props else rest, 0, name, node, root)
             for name, node in nodes.items()}
    rig['handBind'] = {name: row(0, binds[name]) for name in hands}
    inverse = {name: np.linalg.inv(bind) for name, bind in binds.items()}
    aimed_views = {}
    for name, source in scene.bindings['clips'].items():
        tracks, steps = scene.tracks(source)
        duration = float(native['animation.' + source]['length'])
        if duration <= 0 or any(times[-1] > duration + 1e-6 for times, _ in tracks.values()):
            raise ValueError(f'{name}: exported key times do not fit the native timeline')
        visibility = {}
        for prop in props:
            target = nodes[prop], 'scale'
            scale = tracks.get(target)
            if scale is None:
                continue
            times, values = scale
            # The spent effect has a non-unit authored scale. Its positive scale stays on the pose track.
            magnitude = max(float(values(t)[0]) for t in times)
            if any(not np.allclose(values(t), [0] * 3) and not np.allclose(values(t), [magnitude] * 3) for t in times):
                continue
            if len(times) > 1 and target not in steps:
                continue
            visibility[prop] = [[float(t), bool(values(t)[0])] for t in times]
            if magnitude > 0:
                tracks[target] = (times, lambda t, value=magnitude: np.full(3, value))
            else:
                tracks.pop(target)
            steps.pop(target, None)
        compiled = {}
        for part, node in nodes.items():
            if part in visibility and not any(key[1] for key in visibility[part]):
                continue
            def frame(t):
                return part_frame(scene, tracks, t, part, node, root) @ inverse[part]
            samples = sample_times(scene, tracks, node, root, duration)
            keys = sampled_track(samples, frame, inherited_steps(scene, steps, node, root))
            if keys is not None:
                compiled[part] = keys
            elif part in visibility:
                # A visible transient still needs a track when its authored pose equals the mesh bind.
                compiled[part] = [row(0, np.eye(4))]
        samples = sample_times(scene, tracks, root, None, duration)
        view = root_keys(scene, eye, root, tracks, steps, samples, duration, hip)
        clip = {'seconds': duration, 'tracks': compiled, 'visibility': visibility, 'view': view}
        if name in aim_overlay:
            clip['viewOverlayAim'] = True
            layer = aim_overlay.get(name)
            if layer:
                # Bake the parent layer and the child action together.
                overlay, overlay_steps = scene.tracks(layer)
                overlap = tracks.keys() & overlay.keys()
                if overlap or native['animation.' + layer]['length'] != duration:
                    raise ValueError(f'{name}: aimed layer {layer} needs separate channels and the same duration')
                combined = tracks | overlay
                times = sample_times(scene, combined, root, None, duration)
                aimed = root_keys(scene, eye, root, combined, steps | overlay_steps, times, duration, hip)
                key = next((key for key, value in aimed_views.items() if value == aimed), name + '.aimed')
                aimed_views[key] = aimed
                clip['viewAimedVariant'] = key
        rig['clips'][name] = clip
    rig['variants'] = dict(scene.bindings.get('variants', {}))
    return aimed_views


def export_view_tracks(scene, native, eye, root, hip):
    """Generate the held view-only tracks from the same editor camera and ready pose."""
    views = dict(scene.bindings.get('externalViews', {}))
    for role, binding in scene.bindings['viewTracks'].items():
        source = binding['source']
        tracks, steps = scene.tracks(source)
        duration = float(native['animation.' + source]['length'])
        samples = sample_times(scene, tracks, root, None, duration)
        keys = root_keys(scene, eye, root, tracks, steps, samples, duration, hip)
        views[role] = {'keys': keys, **{k: v for k, v in binding.items() if k != 'source'}}
    return views


def skin_mounts(scene):
    """Map the vanilla arm's outer distal corner to the visible authored cube in wrist space."""
    mounts = {}
    mirror = np.diag([-1, 1, 1, 1])
    for channel, spec in scene.bindings['hands'].items():
        if 'skin' not in spec:
            continue
        i = scene.index[spec['skin']]
        wrist = scene.index[spec['node']]
        local = np.linalg.solve(scene.world(wrist, {}, 0), scene.world(i, {}, 0))
        mesh = scene.doc['meshes'][scene.nodes[i]['mesh']]
        vertices = np.concatenate([scene.array(p['attributes']['POSITION']) for p in mesh['primitives']])
        low, high = vertices.min(axis=0), vertices.max(axis=0)
        corner = np.array([{'min': low[0], 'max': high[0]}[spec['cornerX']], high[1], high[2], 1])
        units = scene.hand_reference_scale / scene.units_per_block
        mount = np.eye(4)
        mount[:3, 3] = (local @ corner)[:3] * units
        # The author previews a classic 4 x 12 x 4 pixel skin. Slim skins keep their own width.
        mount[:3, :3] = local[:3, :3] @ np.diag((high - low) * units * 16 / [4, 12, 4])
        mounts[channel] = row(0, mount)[1:]
        if 'mirror' in spec:
            mounts[spec['mirror']] = row(0, mirror @ mount @ mirror)[1:]
    return mounts


def export_anchors(scene, display, root, rest):
    """Convert model locators to the same item coordinates as the combined held mesh."""
    sights = {}
    for name, spec in scene.bindings['sights'].items():
        # SightAnchor applies the named part's runtime delta to this bind-frame pose.
        anchor = scene.basis @ scene.world(scene.index[spec['node']], rest, 0, root)
        yaw, pitch, roll = Rotation.from_matrix(anchor[:3, :3]).as_euler('YXZ', degrees=True)
        sights[name] = {'bone': spec['part'], 'position': np.round(anchor[:3, 3], 7).tolist(),
                        'rotation': np.round([pitch, yaw, roll], 7).tolist()}
    if 'muzzleAnchor' in scene.bindings:
        muzzle = scene.basis @ scene.world(scene.index[scene.bindings['muzzleAnchor']], rest, 0, root)
        display['muzzle'] = {**display.get('muzzle', {}), 'position': np.round(muzzle[:3, 3], 7).tolist()}
    return sights


def share_clip_tracks(rig, shared):
    """Store a clip as a delta only when its source timeline and view agree with the base."""
    for name, base_name in shared.items():
        base, variant = rig['clips'][base_name], rig['clips'][name]
        if any(base.get(key) != variant.get(key) for key in ('seconds', 'view', 'viewOverlayAim', 'viewAimedVariant')):
            continue

        def delta(key):
            a, b = base[key], variant[key]
            return {channel: b.get(channel) for channel in sorted(a.keys() | b.keys())
                    if a.get(channel) != b.get(channel)}

        tracks, visibility = delta('tracks'), delta('visibility')
        if None in visibility.values():
            continue  # A visibility removal needs a standalone clip.
        rig['variants'][name] = {'base': base_name, 'tracks': tracks, 'visibility': visibility}
        del rig['clips'][name]


def write_json(path, doc, indent=None):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(doc, ensure_ascii=False, indent=indent) + '\n', encoding='utf8', newline='\n')


def compile_reload(settings, animations, rig):
    """Derive client windows and server ticks together, using the same authored markers."""
    entries = settings.get('reload', {})
    if not entries:
        return {}, {}
    source_markers = settings['reloadMarkers']
    slots = {}
    cadence = {}
    for opening, spec in entries.items():
        name = spec['clip']
        animation = animations['animation.' + settings['clips'][name]]
        duration = rig['clips'][name]['seconds']
        markers = {}
        for marker in animation.get('markers', []):
            key = marker.get('name')
            if key in source_markers.values():
                if key in markers:
                    raise ValueError(f'{name}: duplicate marker {key}')
                markers[key] = round(float(marker['time']), 6)
        start = markers.get(source_markers['start'], -1)
        contact = markers.get(source_markers['contact'], -1)
        end = markers.get(source_markers['end'], contact)
        if not 0 <= start < contact <= end <= duration:
            raise ValueError(f'{name}: expected {source_markers} in start/contact/end order within the timeline')
        cadence[opening] = {'prepareTicks': round(start * 20), 'insertTicks': max(1, round((end - start) * 20)),
                            'finishTicks': round((duration - end) * 20)}
        if contact < end:
            cadence[opening]['contactTicks'] = max(1, round((contact - start) * 20))
        key = 'reload.' + opening
        requires = spec['requires']
        for suffix, begins, ends in [('start', 0, start), ('insert', start, end), ('finish', end, duration)]:
            binding = {'clip': name, 'window': [begins, ends]}
            if requires:
                binding['requires'] = requires
            if suffix == 'insert':
                binding['markers'] = [{'event': 'roundAccepted', 'seconds': contact}]
            slots[key + '.' + suffix] = binding
        # Supply was already committed in a preceding step. Reuse the authored closing motion.
        slots[key + '.abort.loaded'] = dict(slots[key + '.finish'])
    return slots, cadence


def compile_actions(settings, animations, rig):
    """Use a single source timeline for each whole-clip cycle or magazine action."""
    contracts = {
        'stow': ('magazineRemoved',), 'insert': ('magazineInserted',), 'swap': ('magazineExchanged',),
        'drop': ('magazineRemoved', 'magazineInserted'), 'retain': ('magazineRemoved', 'magazineInserted'),
    }
    slots, magazine, cycle = {}, {}, {}
    for slot, spec in settings.get('actions', {}).items():
        markers = spec.get('markers', {})
        if slot in ('cycle.feed', 'cycle.empty'):
            key = slot.removeprefix('cycle.')
            target = cycle
            expected = ('chambered',) if key == 'feed' else ()
        elif slot.startswith('reload.magazine.'):
            key = slot.removeprefix('reload.magazine.')
            route, _, chamber = key.partition('.')
            if route not in contracts or chamber not in ('', 'empty', 'loaded'):
                raise ValueError(f'Unknown magazine action slot {slot}')
            target = magazine
            expected = contracts[route]
            if route != 'stow' and 'chambered' in markers:
                expected += ('chambered',)
        else:
            raise ValueError(f'Unknown timed action slot {slot}')
        if set(markers) != set(expected):
            raise ValueError(f'{slot}: expected events {expected}')
        clip = spec['clip']
        source = animations['animation.' + settings['clips'][clip]]
        duration = rig['clips'][clip]['seconds']
        ticks = {'ticks': max(1, round(duration * 20))}
        contacts = []
        previous = 0
        for event in expected:
            marker = markers[event]
            times = [m['time'] for m in source.get('markers', []) if m.get('name') == marker]
            if len(times) != 1 or not previous <= times[0] <= duration:
                raise ValueError(f'{clip}: expected one {marker} after {previous} and by {duration}')
            previous = times[0]
            contacts.append({'event': event, 'seconds': previous})
            ticks[event] = round(previous * 20)
        slots[slot] = {'clip': clip, 'markers': contacts, 'requires': spec.get('requires', [])}
        target[key] = ticks
    return slots, magazine, cycle


def release(stage, generated, check):
    """Compare two complete pack trees. Only this weapon's generated directory is published."""
    staged = {p.relative_to(stage) for p in stage.rglob('*') if p.is_file()}
    previous = {p.relative_to(generated) for p in generated.rglob('*') if p.is_file()}
    changed = []
    for path in sorted(staged | previous):
        dest = generated / path
        if path not in staged:
            changed.append((None, dest))
        elif path not in previous or (stage / path).read_bytes() != dest.read_bytes():
            changed.append((stage / path, dest))
    if check:
        for _, dest in changed:
            print('different', dest)
        return bool(changed)
    originals = {}
    try:
        for source, dest in changed:
            originals[dest] = dest.read_bytes() if dest.exists() else None
            if source is None:
                dest.unlink()
            else:
                dest.parent.mkdir(parents=True, exist_ok=True)
                shutil.copyfile(source, dest)
            print('updated', dest)
    except OSError:
        for dest, data in originals.items():
            if data is None:
                dest.unlink(missing_ok=True)
            elif not dest.exists() or dest.read_bytes() != data:
                dest.write_bytes(data)
        raise
    return bool(changed)


def sound_tracks(animations, clips, sounds):
    """Export the editor's sound keys by clip. Preview file paths stay on the author's machine."""
    tracks = {}
    for clip, source in clips.items():
        animation = animations['animation.' + source]
        effects = animation['animators'].get('effects', {})
        cues = []
        for key in effects.get('keyframes', []):
            if key.get('channel') != 'sound':
                continue
            for point in key.get('data_points', []):
                event = point.get('effect', '').strip()
                if event not in sounds:
                    print(f'Ignoring unbound sound {event!r} in {clip}')
                    continue
                cues.append({'seconds': round(key['time'], 6), 'sound': event})
        if cues:
            tracks[clip] = sorted(cues, key=lambda cue: cue['seconds'])
    return tracks


def generate(gltf, marked_project, output, profile):
    project = json.loads(marked_project.read_bytes())
    scene = Scene(gltf, profile)
    settings = profile.bindings
    display = dict(profile.presentation)
    item_model = display.pop('itemModel')
    assets = output / profile.assets
    native = {a['name']: a for a in project['animations']}
    sources = {**settings['parts'], **{name: hand['node'] for name, hand in settings['hands'].items()}}
    nodes = {name: scene.index[source] for name, source in sources.items()}
    root = nodes[settings['rootPart']]
    rest, _ = scene.tracks(settings['clips'][settings['readyClip']])
    eye = eye_matrix(scene, project)
    rig = {'parts': list(settings['parts']), 'clips': {}, 'skinMount': skin_mounts(scene)}
    rig['sights'] = export_anchors(scene, display, root, rest)
    aimed_views = compile_clips(scene, nodes, rig, root, rest, eye, native, settings.get('aimOverlayClips', {}))
    reload_slots, cadence = compile_reload(settings, native, rig)
    action_slots, magazine_timing, cycle_timing = compile_actions(settings, native, rig)
    display['clips'] = {**display.get('clips', {}), **reload_slots, **action_slots}
    audio = sound_tracks(native, settings['clips'], display.get('sounds', {}))
    if audio:
        display['soundTracks'] = audio
    server = dict(profile.gameplay)
    if magazine_timing:
        server['magazineTiming'] = {**server.get('magazineTiming', {}), **magazine_timing}
    if cycle_timing:
        server['cycleTiming'] = {**server.get('cycleTiming', {}), **cycle_timing}
    if cadence:
        server['reloadCadence'] = cadence
    share_clip_tracks(rig, settings.get('shareClips', {}))
    display['props'] = write_meshes(scene, root, nodes, rest, assets)
    write_json(output / profile.server_file, server, 2)
    write_json(output / profile.display_file, display, 2)
    write_json(output / profile.item_file, item_model, 2)
    for name, clip in rig['clips'].items():
        path = profile.clip_file(name)
        write_json(assets / path, clip)
        rig['clips'][name] = profile.location(path)
    write_json(assets / profile.rig_file, rig, 2)
    views = export_view_tracks(scene, native, eye, root, np.asarray(rig['hipView']))
    views.update({name: {'keys': keys} for name, keys in aimed_views.items()})
    write_json(assets / profile.view_file, views)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('gltf', type=Path)
    parser.add_argument('--marked-project', type=Path, required=True, help='project snapshot from the same editor state')
    parser.add_argument('--output', type=Path, help='candidate pack location, or scratch directory for --check/--publish')
    parser.add_argument('--profile', type=Path, default=DEFAULT_PROFILE, help='authoring and export bindings')
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--publish', action='store_true', help='publish the complete generated set')
    mode.add_argument('--check', action='store_true', help='compare every generated file with the working tree')
    args = parser.parse_args()
    profile = ExportProfile(args.profile)
    if args.output is not None:
        if args.output.resolve().is_relative_to(profile.generated.resolve()):
            parser.error('choose a staging directory outside the published pack')
        args.output.mkdir(parents=True, exist_ok=True)
    if args.publish or args.check:
        # Only files produced by this invocation belong to the release.
        with tempfile.TemporaryDirectory(dir=args.output) as temp:
            stage = Path(temp)
            generate(args.gltf, args.marked_project, stage, profile)
            if release(stage, profile.generated, args.check) and args.check:
                raise SystemExit(1)
    elif args.output is not None:
        generate(args.gltf, args.marked_project, args.output, profile)
    else:
        parser.error('choose --publish, --check or --output <candidate-directory>')
