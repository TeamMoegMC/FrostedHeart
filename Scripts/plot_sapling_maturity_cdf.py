"""Plot exact discrete CDFs using the current production Java hazard methods.

Run: python3 Scripts/plot_sapling_maturity_cdf.py [--ticks-only]
Requires system librsvg/Cairo, a Chinese font and Java 17+.
"""
from pathlib import Path
import csv
import re
import io
import os
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / 'build' / 'sapling-maturity-plot'
BUILD.mkdir(parents=True, exist_ok=True)
source = (ROOT / 'src/main/java/com/teammoeg/frostedheart/content/agriculture/tree/CultivatedOakBlockEntity.java').read_text()
start = source.index('    /** Linear per-opportunity')
end = source.index('    private void tryGenerate', start)
bonus_scale = re.search(r'ACCELERATED_BONUS_SCALE = ([^;]+);', source).group(1)
java = '''import java.util.*;
public class CultivatedOakBlockEntity {
private static final Map<Double,Double> MATURITY_SLOPES = new HashMap<>();
private static final double ACCELERATED_BONUS_SCALE = BONUS_SCALE;
METHODS
public static void main(String[] args) {
 Locale.setDefault(Locale.ROOT);
 System.out.println("n,tick,progress,hazard,cdf");
 for(int n:new int[]{16,8,4,2}) {
  double alive=1,mean=0;
  int step=(int)Math.round(16*(n==16?1:acceleratedMultiplier(16.0/n)));
  double h=step/256.0;
  System.out.printf("%d,0,0,0,0%n",n);
  for(int k=1;k<=(384+step-1)/step;k++) {
   double p=k*h,q=maturityProbability(Math.min(1.5,p),h);
   mean+=p*alive*q;
   alive*=1-q;
   System.out.printf("%d,%d,%.17g,%.17g,%.17g%n",n,k,p,q,1-alive);
  }
  if(Math.abs(mean-1)>1e-12 || Math.abs(alive)>1e-12)
   throw new AssertionError("Distribution or mean changed: N="+n+" mean="+mean);
 }
}
}'''.replace('METHODS', source[start:end]).replace('= BONUS_SCALE;', '= '+bonus_scale+';')
java_path = BUILD / 'CultivatedOakBlockEntity.java'
java_path.write_text(java)
result = subprocess.run(['java', str(java_path)], check=True, capture_output=True, text=True)
rows = list(csv.DictReader(io.StringIO(result.stdout)))
# Render SVG through the system librsvg/Cairo libraries; no Python packages needed.
import ctypes as C
import ctypes.util
from html import escape
TICKS_ONLY = '--ticks-only' in sys.argv
W,H=2100,950 if TICKS_ONLY else 1490
parts=[f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">',
       '<rect width="100%" height="100%" fill="white"/>',
       '<g font-family="Noto Sans CJK SC, sans-serif" fill="#26374a">']
def text(x,y,value,size=27,anchor='start',color='#26374a',extra=''):
    parts.append(f'<text x="{x}" y="{y}" font-size="{size}" text-anchor="{anchor}" fill="{color}" {extra}>{escape(value)}</text>')
def line(x1,y1,x2,y2,color='#dce3eb',width=2,extra=''):
    parts.append(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" stroke-width="{width}" {extra}/>')
text(W/2,63,'树苗截至当前生长刻已成熟的累计概率',45,'middle')
text(W/2,112,'线性递增 hazard · 加速仅保留原额外倍率的 30% · 3/4 进度前不成熟',26,'middle','#526172')
styles=[(16,'无加速（16 刻）','#2171b5','',4),
        (8,'基础加速 ×1.31','#15946e','',4),
        (4,'高级加速 ×1.88','#e28b25','',9),
        (2,'终极加速 ×3.13','#8b40b5','stroke-dasharray="13 9"',4)]
for j,(n,label,color,dash,width) in enumerate(styles):
    x=180+j*480
    line(x,161,x+65,161,color,width,dash)
    text(x+80,171,label,26)
left,right=165,1970
panels = ((250,680,'tick',24),) if TICKS_ONLY else ((250,680,'progress',1.6),(875,1305,'tick',24))
for panel,(top,bottom,key,xmax) in enumerate(panels):
    X=lambda x:left+x/xmax*(right-left)
    Y=lambda y:bottom-y*(bottom-top)
    text(left,top-30,'按归一化生长进度比较' if key=='progress' else '按实际有效生长刻数比较',29)
    if key=='progress':
        parts.append(f'<rect x="{left}" y="{top}" width="{X(.75)-left}" height="{bottom-top}" fill="#eff3f8"/>')
    for tick in range(6):
        y=tick/5
        line(left,Y(y),right,Y(y))
        text(left-20,Y(y)+9,f'{tick*20}%',25,'end')
    xticks=[0,.25,.5,.75,1,1.25,1.5] if key=='progress' else list(range(0,25,2))
    for tick in xticks:
        line(X(tick),bottom,X(tick),bottom+8,'#8c99a9')
        text(X(tick),bottom+41,f'{tick:g}',25,'middle')
    line(left,top,left,bottom,'#8c99a9')
    line(left,bottom,right,bottom,'#8c99a9')
    text((left+right)/2,bottom+91,'归一化进度 = 生长刻数 ÷ 该档标准周期刻数' if key=='progress' else '从种下开始的有效生长刻数（非游戏 tick）',28,'middle')
    text(48,(top+bottom)/2,'累计成熟概率',27,'middle',extra=f'transform="rotate(-90 48 {(top+bottom)/2})"')
    for n,label,color,dash,width in styles:
        data=[r for r in rows if int(r['n'])==n]
        ys=[float(r['cdf']) for r in data]
        assert all(0<=v<=1 for v in ys) and all(a<=b for a,b in zip(ys,ys[1:]))
        path=f'M {X(0)} {Y(0)}'
        for row in data[1:]:
            path+=f" H {X(min(xmax,float(row[key])))} V {Y(float(row['cdf']))}"
        path+=f' H {right}'
        opacity='opacity="0.65"' if n==4 else ''
        parts.append(f'<path d="{path}" fill="none" stroke="{color}" stroke-width="{width}" {dash} {opacity}/>')
    if key=='progress':
        line(X(.75),top,X(.75),bottom,'#8c99a9',2,'stroke-dasharray="5 7"')
        text(X(.35),Y(.45),'此区间不成熟',29,'middle','#718096')
        text(X(1.05),Y(.32),'基础 / 高级 / 终极期望刻数',24,color='#70417f')
        text(X(1.05),Y(.22),'约 12.19 / 8.53 / 5.12',24,color='#70417f')
text(left,H-60,'按 Sₖ = Sₖ₋₁(1 − qₖ)、Fₖ = 1 − Sₖ 精确计算；阶梯在该刻判定后上升；四档归一化期望均为 1。',23,color='#526172')
text(left,H-20,'仅展示成熟概率判定；木头不足、光照/温度限制及空间阻塞的额外等待未计入。',23,color='#526172')
parts+=['</g></svg>']
svg=''.join(parts).encode()
(BUILD/'sapling-linear-maturity-cdf.svg').write_bytes(svg)
rsvg=C.CDLL(ctypes.util.find_library('rsvg-2'))
cairo=C.CDLL(ctypes.util.find_library('cairo'))
rsvg.rsvg_handle_new_from_data.argtypes=[C.c_char_p,C.c_size_t,C.POINTER(C.c_void_p)]
rsvg.rsvg_handle_new_from_data.restype=C.c_void_p
cairo.cairo_image_surface_create.argtypes=[C.c_int,C.c_int,C.c_int]
cairo.cairo_image_surface_create.restype=C.c_void_p
cairo.cairo_create.argtypes=[C.c_void_p];cairo.cairo_create.restype=C.c_void_p
class Viewport(C.Structure):
    _fields_=[('x',C.c_double),('y',C.c_double),('width',C.c_double),('height',C.c_double)]
rsvg.rsvg_handle_render_document.argtypes=[C.c_void_p,C.c_void_p,C.POINTER(Viewport),C.POINTER(C.c_void_p)]
rsvg.rsvg_handle_render_document.restype=C.c_int
cairo.cairo_surface_write_to_png.argtypes=[C.c_void_p,C.c_char_p]
cairo.cairo_surface_write_to_png.restype=C.c_int
error=C.c_void_p()
handle=rsvg.rsvg_handle_new_from_data(svg,len(svg),C.byref(error));assert handle
surface=cairo.cairo_image_surface_create(0,W,H)
context=cairo.cairo_create(surface)
assert rsvg.rsvg_handle_render_document(handle,context,C.byref(Viewport(0,0,W,H)),C.byref(error))
name = 'sapling-linear-maturity-cdf-ticks.png' if TICKS_ONLY else 'sapling-linear-maturity-cdf.png'
output=ROOT/'docs/climate/validation'/name
output.parent.mkdir(parents=True,exist_ok=True)
assert cairo.cairo_surface_write_to_png(surface,os.fsencode(output))==0
print(output)
print('PASS: source-derived exact CDFs, monotonicity, total mass and four means = 1')
