"""只读解析两个仓库的结构 NBT。用 --pack 指定包含 kubejs 的整合包根目录。"""
import argparse, gzip, struct, re, json, os, zipfile
from datetime import date
from pathlib import Path
from collections import Counter
ROOT = Path(__file__).resolve().parents[1]
class Reader:
    def __init__(self, data): self.data, self.i = data, 0
    def read(self, n):
        result = self.data[self.i:self.i+n]; self.i += n
        assert len(result) == n
        return result
    def num(self, fmt): return struct.unpack('>'+fmt, self.read(struct.calcsize('>'+fmt)))[0]
    def string(self): return self.read(self.num('H')).decode('utf-8', errors='replace')
    def tag(self, t):
        if t in range(1,7): return self.num({1:'b',2:'h',3:'i',4:'q',5:'f',6:'d'}[t])
        if t == 7: return list(self.read(self.num('i')))
        if t == 8: return self.string()
        if t == 9:
            sub, n = self.num('B'), self.num('i')
            return [self.tag(sub) for _ in range(n)]
        if t == 10:
            result = {}
            while True:
                sub = self.num('B')
                if not sub: return result
                name = self.string(); result[name] = self.tag(sub)
        if t in (11,12): return [self.num('i' if t==11 else 'q') for _ in range(self.num('i'))]
        raise ValueError(t)
def parse(path):
    data = path.read_bytes()
    if data[:2] == bytes([31,139]): data = gzip.decompress(data)
    r = Reader(data); t = r.num('B'); r.string(); result = r.tag(t)
    assert r.i == len(data), path
    return result
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--pack', type=Path, default=ROOT.parent/'TheWinterRescue')
pack = parser.parse_args().pack.resolve()
source = (ROOT/'src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java').read_text(encoding='utf-8')
building = set(re.findall(r'REGISTRATE.block\("([^"\n]+)"', source.split('REGISTRATE.setCreativeTab(FHTabs.BUILDING_BLOCKS);')[1].split('REGISTRATE.setCreativeTab(FHTabs.FUNCTIONAL_BLOCKS);')[0]))
# 优先使用整合包覆盖翻译，其次项目资源，再次本地依赖语言资源。
translations = {}
def load_language(data):
    translations.update(json.loads(data))
cache = Path(os.environ.get('GRADLE_USER_HOME', Path.home()/'.gradle'))/'caches'
for jar in sorted((cache/'modules-2/files-2.1').rglob('*.jar')) + sorted((pack/'mods').glob('*.jar')):
    with zipfile.ZipFile(jar) as archive:
        for entry in archive.namelist():
            if re.fullmatch(r'assets/[^/]+/lang/zh_cn.json', entry):
                try:
                    load_language(archive.read(entry))
                except json.JSONDecodeError as exc:
                    print(f'跳过无法解析的译名文件 {jar.name}/{entry} ({exc})')
assets = cache/'forge_gradle/assets'
for index in sorted((assets/'indexes').glob('*.json')):
    entry = json.loads(index.read_bytes()).get('objects',{}).get('minecraft/lang/zh_cn.json')
    if entry:
        digest = entry['hash']
        load_language((assets/'objects'/digest[:2]/digest).read_bytes())
for base in (ROOT/'src/main/resources/assets', pack/'kubejs/assets'):
    for path in sorted(base.rglob('*.json')):
        if path.name == 'zh_cn.json' or 'zh_cn' in path.parts:
            load_language(path.read_bytes())
reference_names = {'chisel:laboratory/directionleft': '实验室方块·向左标识', 'chisel:laboratory/directionright': '实验室方块·向右标识', 'chisel:laboratory/infocon': '实验室方块·信息面板', 'chisel:laboratory/wallvents': '实验室方块·墙面通风口', 'comforts:hammock_orange': '橙色吊床', 'comforts:rope_and_nail': '绳索与钉子', 'comforts:sleeping_bag_white': '白色睡袋', 'create:cut_calcite_bricks_slab': '切制方解石砖台阶', 'create:cut_calcite_bricks_stairs': '切制方解石砖楼梯', 'create:polished_cut_calcite_stair': '磨制切制方解石楼梯', 'engineersdecor:iron_bulb_light': '铁制灯泡灯', 'handcrafted:kitchen_hood_pipe': '厨房抽油烟机管道', 'rankine:bronze_bars': '青铜栏杆', 'rankine:bronze_sheetmetal': '青铜钣金块', 'rankine:bronze_sheetmetal_slab': '青铜钣金台阶', 'rankine:bronze_trapdoor': '青铜活板门', 'rankine:charred_fence': '炭化木栅栏', 'rankine:charred_log': '炭化原木', 'rankine:charred_planks': '炭化木板', 'rankine:charred_pressure_plate': '炭化木压力板', 'rankine:charred_slab': '炭化木台阶', 'rankine:charred_stairs': '炭化木楼梯', 'rankine:cvd_glass': '化学气相沉积玻璃', 'rankine:loam': '壤土', 'rankine:refractory_bricks_wall': '耐火砖墙', 'rankine:steel_trapdoor': '钢活板门', 'snowyspirit:snow_globe': '雪景球'}
def localized(name):
    namespace, key = name.split(':',1)
    for prefix in ('block', 'item'):
        result = translations.get(f'{prefix}.{namespace}.{key.replace("/", ".")}')
        if result: return str(result).replace('|', r'\|').replace('\n',' ')
    return reference_names[name] + '（参考译名）' if name in reference_names else '（本地语言资源未提供中文名）'
def category(name):
    key = name.split(':')[-1]
    if name == 'minecraft:jigsaw': return '结构辅助方块'
    if key in ('snow', 'snow_block', 'ice', 'packed_ice', 'blue_ice', 'thin_ice', 'layered_thin_ice'): return '普通冰雪'
    if key.startswith('potted_') or any(x in key for x in ('leaves','sapling','mushroom','flower','grass','fern','vine','bush','cactus','azalea','roots','crop')): return '普通植物'
    if any(x in key for x in ('oak_', 'spruce_', 'birch_', 'jungle_', 'acacia_', 'mangrove_', 'cherry_', 'bamboo_', 'charred_', 'treated_wood', 'treated_fence')) or key.endswith(('_log','_wood','_planks')) or name == 'charcoal_pit:log_pile': return '普通木材/木制构件'
    if any(x in key for x in ('ore','metal','iron','gold','copper','steel','aluminum','silver','lead','zinc','tin_block','diamond','emerald','netherite')): return '★可能异常'
    if name.startswith('frostedheart:') and key in building: return '专用建筑块'
    if any(x in key for x in ('stone','andesite','diorite','granite','deepslate','tuff','calcite','basalt','blackstone','prismarine','quartz','bricks','brick','concrete','terracotta')): return '石质/矿物建筑块'
    return '★可能异常'
def contents(value, location, lines):
    if isinstance(value, dict):
        if 'LootTable' in value: lines.append(f'- {location}：LootTable `{value["LootTable"]}`')
        if 'id' in value and ('Count' in value or 'count' in value):
            lines.append(f'- {location}：`{value["id"]}` × {value.get("Count",value.get("count"))}；NBT `{json.dumps(value,ensure_ascii=False,sort_keys=True)}`')
        for k,v in value.items():
            if isinstance(v,(dict,list)): contents(v, location+'/'+str(k), lines)
    elif isinstance(value,list):
        for i,v in enumerate(value): contents(v, location+'/'+str(i), lines)
paths = []
for label, base in [('FH 发布模板',ROOT/'src/main/resources/data'),('FH generated 参考模板',ROOT/'generated'),('整合包模板',pack/'kubejs/data')]:
    for p in sorted(base.rglob('*.nbt')):
        parts = p.relative_to(base).parts
        if 'structures' in parts and not {'ponder', 'multiblocks'}.intersection(parts):
            paths.append((label,p,base))
totals = Counter(label for label,_,_ in paths)
if not totals['整合包模板']:
    print('未找到整合包结构，请用 --pack 指定包含 kubejs 的目录。')
lines = [
    '# 建筑结构材料与容器清单', '',
    f'- 状态　模板静态清单，{date.today().isoformat()} 生成。',
    f'- 范围　共 {len(paths)} 份结构 NBT，其中 FH 发布模板 {totals["FH 发布模板"]} 份、generated 参考模板 {totals["FH generated 参考模板"]} 份、整合包模板 {totals["整合包模板"]} 份。排除 Ponder 和多方块模板。',
    '- 代码锚点　[清单生成脚本](../../Scripts/structure_material_inventory.py) 的 `category` 和 `contents`，以及 [FHBlocks](../../src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java) 的 `BUILDING_BLOCKS` 注册段。',
    '- 重新生成　在 FH 根目录运行 `python Scripts/structure_material_inventory.py --pack "<含 kubejs 的整合包根目录>"`。', '',
    '## 如何读表', '',
    '**★可能异常** 的方块排在每张表的前面，供复核可回收资源和建筑收益。星号按方块 ID 和注册分组筛选，未计算价格、实际掉落或生成概率。矿石、金属、宝石及未能归入普通类别的方块都会标星。普通冰雪、植物、木材、石质构件、FH 专用建筑块和拼图辅助方块单独分类。', '',
    '数量按方块位置统计，双层台阶占一格。空气和 `structure_void` 省略。同一份模板的多套调色板（palette）分别列出，每次放置只使用其中一套。参考模板、旧版模板和整合包覆盖文件单列，收录的模板中也有未接入自然生成的建筑。', '',
    '名称优先使用整合包 KubeJS 覆盖，其次使用项目资源、已安装模组与本地依赖。中文语言文件仍用英文的条目保留原文，补充的旧版方块名称标为“参考译名”。', '',
    '容器与物品部分按坐标或 NBT 路径列出原始记录。`minecraft:air` 和数量为零的条目表示空位。装饰方块保存的材料也在其中，例如 `create:copycat_panel` 的 `Item`。战利品表只列 `LootTable` ID。', '',
]
for label,p,base in paths:
    d=parse(p); blocks=d.get('blocks',[]); palettes=d.get('palettes',[d.get('palette',[])])
    rel = p.relative_to(pack if base == pack/'kubejs/data' else ROOT).as_posix()
    lines += [f'## {label} · {p.relative_to(base).as_posix()}','',f'源文件 `{rel}`，尺寸 `{d.get("size")}`，实体数 {len(d.get("entities",[]))}。','']
    for idx,palette in enumerate(palettes):
        counts=Counter(palette[b['state']]['Name'] for b in blocks)
        assert sum(counts.values()) == len(blocks)
        lines += [f'### 方块（palette {idx+1}）','', '| 方块 ID | 本地化名字 | 数量 | 标记 |','|---|---|---:|---|']
        for name,n in sorted(counts.items(), key=lambda entry: (category(entry[0]) != '★可能异常', entry[0])):
            if name not in ('minecraft:air','minecraft:cave_air','minecraft:void_air','minecraft:structure_void'): lines.append(f'| `{name}` | {localized(name)} | {n} | {category(name)} |')
        lines += ['']
    lines += ['### 容器与物品','']; found=[]
    for b in blocks:
        nbt=b.get('nbt',{}); name=palettes[0][b['state']]['Name']
        loc=f'{name} @ {b["pos"]}'
        before=len(found); contents(nbt,loc,found)
        if before==len(found) and (any(x in name for x in ('chest','barrel','shulker','furnace','hopper','dispenser','dropper','brewing')) or 'Items' in nbt): found.append(f'- {loc}：模板未存物品或 LootTable。')
    contents(d.get('entities',[]),'实体',found)
    lines += (found or ['模板未存容器物品、实体物品或 LootTable。'])+['']
out=ROOT/'docs/worldgen/structure-material-inventory.md'
out.write_text('\n'.join(lines), encoding='utf-8')
print(f'已解析 {len(paths)} 个模板，报告 {out}，{out.stat().st_size} 字节')
