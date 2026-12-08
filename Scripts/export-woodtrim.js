/** Export the currently open WoodTrimSeam project from Blockbench Desktop to FH's asset directory.
 * Run exportWoodTrim(write) in a disposable project tab.
 * The callback receives a path relative to assets/frostedheart and text (base64 for PNG).
 * Uses the editor's own face ordering, normals, UVs, hierarchy and animation interpolators.
 */
function exportWoodTrim(write) {
    const dir = 'models/item/woodtrim', sprite = 'frostedheart:item/woodtrim/atlas';
    const refillPart = 'refill_cartridge';
    const refillTexture = 'frostedheart:item/woodtrim/refill_cartridge';
    const rest = Animation.all.find(a => a.name === 'animation.exterior_study');
    const atlas = Texture.all.find(t => t.name === 'Mosin-PixelStyle-256.png');
    if (!rest || !atlas) throw Error('Expected WoodTrimSeam and its Mosin atlas');
    Modes.options.animate.select();
    const pose = (clip, time) => {
        clip.select(); Timeline.time = time; Animator.preview(); Project.model_3d.updateMatrixWorld(true);
    };
    pose(rest, 0);
    // Art X points forward. The native OBJ loader consumes corner-frame block coordinates.
    const u = 1 / 32;
    const basis = new THREE.Matrix4().set(0,0,u,.5, 0,u,0,.4875, -u,0,0,.646875, 0,0,0,1);
    const parts = new Map();
    const animated = new Set(Animation.all.flatMap(a => Object.values(a.animators)
        .filter(b => b.keyframes?.length).map(b => b.uuid)));
    const decimals = x => Number(x.toFixed(7));
    function put(map, list, values) {
        const key = values.map(decimals).join(' ');
        if (!map.has(key)) { list.push(key); map.set(key, list.length); }
        return map.get(key);
    }
    for (const mesh of Mesh.all) {
        let group = mesh.parent;
        while (group instanceof Group && !animated.has(group.uuid)) group = group.parent;
        const aliases = {'圆环显示对齐':'ring_align', '尾段显示对齐':'tail_align'};
        const id = group instanceof Group ? (aliases[group.name] ?? group.name) : 'body';
        if (!parts.has(id)) parts.set(id, {group, positions:[], normals:[], uvs:[], faces:[], maps:[new Map(),new Map(),new Map()]});
        const p = parts.get(id), geo = mesh.mesh.geometry;
        const matrix = basis.clone().multiply(mesh.mesh.matrixWorld);
        const normal = new THREE.Matrix3().getNormalMatrix(matrix);
        const pos = new THREE.Vector3(), n = new THREE.Vector3(), uv = new THREE.Vector2();
        const vertices = [];
        for (let i = 0; i < geo.attributes.position.count; i++) {
            const vi = put(p.maps[0], p.positions, pos.fromBufferAttribute(geo.attributes.position,i).applyMatrix4(matrix).toArray());
            const ti = put(p.maps[1], p.uvs, uv.fromBufferAttribute(geo.attributes.uv,i).toArray());
            const ni = put(p.maps[2], p.normals, n.fromBufferAttribute(geo.attributes.normal,i).applyNormalMatrix(normal).toArray());
            vertices.push(`${vi}/${ti}/${ni}`);
        }
        for (let i=0; i<geo.index.count; i+=3) p.faces.push([0,1,2].map(j => vertices[geo.index.getX(i+j)]).join(' '));
    }
    const children = {}, clips = {};
    for (const [id,p] of parts) {
        const fields = [['v',p.positions],['vt',p.uvs],['vn',p.normals],['f',p.faces]];
        const material = id === refillPart ? 'refill_cartridge.mtl' : 'atlas.mtl';
        const texture = id === refillPart ? refillTexture : sprite;
        write(`${dir}/${id}.obj`, [`mtllib ${material}`,`o ${id}`,'usemtl woodtrim',...fields.flatMap(([k,v])=>v.map(row=>`${k} ${row}`))].join('\n')+'\n');
        const model = {loader:'forge:obj',model:`frostedheart:${dir}/${id}.obj`,mtl_override:material,automatic_culling:false,flip_v:true,textures:{particle:texture}};
        if (id === refillPart) {
            // Transient geometry is a separate model so the static item never draws it.
            const paint = Texture.all.find(t => t.name === 'WoodTrim-Cartridge-2x-Rim.png');
            if (!paint) throw Error('Missing WoodTrim cartridge texture');
            write(`${dir}/${id}.json`, JSON.stringify(model, null, 2)+'\n');
            write(`${dir}/${material}`, `newmtl woodtrim\nKd 1 1 1\nmap_Kd ${texture}\n`);
            write('textures/item/woodtrim/refill_cartridge.png', paint.getBase64());
            continue;
        }
        children[id] = model;
        if (id !== 'body') p.inverse = basis.clone().multiply(p.group.mesh.matrixWorld).invert();
    }
    // Source-timeline seconds used by the in-game inspection gesture.
    const inspectionWindow = {start: 0.70, end: 1.45};
    const identity = [1,0,0, 0,1,0, 0,0,1, 0,0,0];
    const affineComponents = [0,1,2, 4,5,6, 8,9,10, 12,13,14];
    for (const animation of Animation.all) {
        if (['animation.held_cycle', 'animation.held_refill', 'animation.fh_aim', 'animation.fh_cycle_aim'].includes(animation.name)) continue;
        const times = new Set([0, animation.length]);
        for (let frame = 1; frame / 60 < animation.length; frame++) times.add(decimals(frame / 60));
        for (const animator of Object.values(animation.animators)) {
            for (const key of animator.keyframes || []) times.add(key.time);
        }
        const tracks = {};
        for (const time of [...times].sort((a, b) => a - b)) {
            pose(animation, time);
            for (const [id, part] of parts) {
                if (!part.inverse) continue;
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
        const name = animation.name.replace(/^animation\./, '');
        const clip = {seconds: animation.length, tracks};
        if (name === 'exterior_study') {
            clip.playback = inspectionWindow;
            for (const [part, keys] of Object.entries(tracks)) {
                tracks[part] = keysForPlayback(keys, inspectionWindow);
            }
        }
        clips[name] = clip;
    }
    // import-woodtrim-first-person.py adds the authored player, held-cycle and held-refill tracks from native glTF.
    pose(rest,0);
    write(`${dir}/parts.json`,JSON.stringify({loader:'forge:composite',textures:{particle:sprite},children},null,2)+'\n');
    write(`${dir}/atlas.mtl`,`newmtl woodtrim\nKd 1 1 1\nmap_Kd ${sprite}\n`);
    write('textures/item/woodtrim/atlas.png',atlas.getBase64());
    write('animations/handheld/woodtrim.json',JSON.stringify({parts:[...parts.keys()],clips})+'\n');
    return {parts:[...parts.keys()],triangles:[...parts.values()].reduce((n,p)=>n+p.faces.length,0),clips:Object.keys(clips)};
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
