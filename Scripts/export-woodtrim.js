/** Export the optional study clips using the same profile as the playable model.
 * Run in a disposable study tab, passing the parsed weapon.json and the asset writer.
 * The playable model and rig are published by import-woodtrim-first-person.py.
 */
function exportWoodTrimExperiments({bindings: profile}, write) {
    const {coordinates, studies} = profile;
    const animations = new Map(Animation.all.map(clip => [clip.name, clip]));
    const rest = animations.get(`animation.${studies.reference}`);
    if (!rest) throw Error(`Missing study reference ${studies.reference}`);
    Modes.options.animate.select();
    const pose = (clip, time) => {
        clip.select(); Timeline.time = time; Animator.preview(); Project.model_3d.updateMatrixWorld(true);
    };
    pose(rest, 0);
    const basis = new THREE.Matrix4().set(
        ...coordinates.axes.flatMap((axis, i) => [...axis.map(v => v / coordinates.unitsPerBlock), coordinates.origin[i]]),
        0, 0, 0, 1
    );
    const parts = new Map();
    const animated = new Set(Animation.all.flatMap(a => Object.values(a.animators)
        .filter(b => b.keyframes?.length).map(b => b.uuid)));
    const decimals = x => Number(x.toFixed(7));
    const aliases = new Map(Object.entries(profile.parts).map(([id, node]) => [node, id]));
    for (const mesh of Mesh.all) {
        let group = mesh.parent;
        while (group instanceof Group && !animated.has(group.uuid)) group = group.parent;
        if (!(group instanceof Group)) continue;
        const id = aliases.get(group.name) ?? group.name;
        if (!parts.has(id)) parts.set(id, {group, inverse: basis.clone().multiply(group.mesh.matrixWorld).invert()});
    }
    const identity = [1,0,0, 0,1,0, 0,0,1, 0,0,0];
    const affineComponents = [0,1,2, 4,5,6, 8,9,10, 12,13,14];
    for (const [name, spec] of Object.entries(studies.clips)) {
        const animation = animations.get(`animation.${spec.source ?? name}`);
        if (!animation) continue;
        const times = new Set([0, animation.length]);
        for (let frame = 1; frame / 60 < animation.length; frame++) times.add(decimals(frame / 60));
        for (const animator of Object.values(animation.animators)) {
            for (const key of animator.keyframes || []) times.add(key.time);
        }
        const tracks = {};
        for (const time of [...times].sort((a, b) => a - b)) {
            pose(animation, time);
            for (const [id, part] of parts) {
                const matrix = basis.clone().multiply(part.group.mesh.matrixWorld).multiply(part.inverse);
                const components = affineComponents.map(index => decimals(matrix.elements[index]));
                (tracks[id] ??= []).push([decimals(time), ...components]);
            }
        }
        for (const [part, rows] of Object.entries(tracks)) {
            const staysAtRest = rows.every(row => identity.every((value, i) => Math.abs(row[i + 1] - value) < 1e-7));
            if (staysAtRest) delete tracks[part];
            else tracks[part] = reduceTrack(rows);
        }
        const clip = {seconds: animation.length, tracks};
        if (spec.playback) {
            clip.playback = spec.playback;
            for (const [part, keys] of Object.entries(tracks)) {
                tracks[part] = keysForPlayback(keys, spec.playback);
            }
        }
        write(spec.file.slice(spec.file.indexOf(':') + 1), JSON.stringify(clip) + '\n');
    }
    pose(rest, 0);
}

/** Keep the reduced keys in the playback interval and one interpolation neighbor on each side.
 * Times remain on the source timeline so even the boundary poses use the original key pairs.
 */
function keysForPlayback(keys, {start, end}) {
    let first = 0;
    let last = keys.length - 1;
    while (first < last && keys[first + 1][0] < start) first++;
    while (last > first && keys[last - 1][0] > end) last--;
    return keys.slice(first, last + 1);
}

/** Keep the endpoints of each span that reproduces all sampled matrix components within tolerance. */
function reduceTrack(rows) {
    const kept = [rows[0]];
    function keepSpan(first, last) {
        const start = rows[first];
        const end = rows[last];
        let worstError = 0.000018;
        let split = -1;
        for (let i = first + 1; i < last; i++) {
            const row = rows[i];
            const fraction = (row[0] - start[0]) / (end[0] - start[0]);
            for (let component = 1; component < row.length; component++) {
                const interpolated = start[component] + (end[component] - start[component]) * fraction;
                const error = Math.abs(row[component] - interpolated);
                if (error > worstError) {
                    worstError = error;
                    split = i;
                }
            }
        }
        if (split < 0) {
            kept.push(end);
        } else {
            keepSpan(first, split);
            keepSpan(split, last);
        }
    }
    keepSpan(0, rows.length - 1);
    return kept;
}
