package com.teammoeg.frostedheart.content.plc;

import net.minecraft.client.resources.language.I18n;
import java.util.List;

/** Resolve translations at use time so language changes also affect offline exports. */
final class PlcHelp {
    static String tr(String key, Object... args) {
        return I18n.get("gui.frostedheart.plc." + key, args);
    }

    record Page(String id) {
        String title() { return tr("help." + id + ".title"); }
        String body() { return tr("help." + id + ".body"); }
    }

    static final List<Page> PAGES = List.of(
            new Page("intro"), new Page("inverter"), new Page("pin"), new Page("yield"),
            new Page("types"), new Page("flash"), new Page("functions"), new Page("debug"),
            new Page("budget"), new Page("faces"));

    static String prompt() {
        var text = new StringBuilder(tr("agent", Plc.codeLimit())).append('\n');
        for (Page page : PAGES) text.append('\n').append(page.title()).append('\n').append(page.body()).append('\n');
        return text.append(api()).append('\n').append(tr("request")).append('\n').toString();
    }

    private static void section(StringBuilder text, String id, String... examples) {
        String prefix = "api." + id + ".";
        text.append("\n# ").append(tr(prefix + "title")).append('\n');
        for (int i = 0; i < examples.length; i++)
            text.append(examples[i]).append("  ").append(tr(prefix + i)).append('\n');
    }

    private static String api() {
        var text = new StringBuilder();
        section(text, "statements",
                "PIN[i] = 15 - PIN[0];",
                "yield; / yield x;",
                "return; / return x;",
                "let x=1; var y=2;",
                "if (x) y=1; else y=0;",
                "switch(x){case 1: y=2; break; default: y=0;}",
                "for(let i=0;i<4;i++) PIN[i]=0;",
                "for(let v of a) y+=v; / for(let k in o) y+=o[k];",
                "while(x>0) x--; / do { x++; } while(x<4);",
                "function f(x){return x+1;} / let g=x=>x+1;",
                "let f=function(x){return x;};");
        section(text, "faces",
                "write('east', PIN[0]);",
                "let s = read('west');");
        section(text, "operators",
                "(a+b)*c / (a=1,b=2)",
                "o.x / o[k] / a[i] / f(x)",
                "o?.x / o?.[k] / f?.(x)",
                "++i / --i / i++ / i--",
                "+x / -x / !x / ~x",
                "typeof x / void f() / delete o.x",
                "a ** b",
                "a*b / a/b / a%b",
                "a+b / a-b",
                "x << n / x >> n / x >>> n",
                "a < b / a <= b / a > b / a >= b",
                "k in o / i in a",
                "a instanceof Array",
                "a == b / a != b / a === b / a !== b",
                "a & b / a ^ b / a | b",
                "a && b / a || b / a ?? b",
                "test ? x : y",
                "x = y",
                "x += y / x -= y / x *= y / x /= y / x %= y / x **= y",
                "x &= y / x ^= y / x |= y / x <<= y / x >>= y / x >>>= y",
                "x &&= y / x ||= y / x ??= y");
        section(text, "arrays",
                "Array.isArray(x) / Array.of(1,2)",
                "Array.from(s) / Array.from(a, x=>x*2)",
                "a.length / a.at(-1)",
                "a.push(x,y) / a.unshift(x,y)",
                "a.pop() / a.shift() / a.clear()",
                "a.splice(i,n,x,y)",
                "a.slice(i,end) / a.concat(b,x)",
                "a.indexOf(x,i) / a.lastIndexOf(x,i) / a.includes(x,i)",
                "a.join(',') / a.flat(2)",
                "a.copyWithin(i,start,end) / a.fill(x,start,end)",
                "a.reverse() / a.sort() / a.sort((x,y)=>x-y)",
                "a.map(x=>x*2) / a.filter(x=>x>0)",
                "a.flatMap(x=>[x,x]) / a.forEach(f)",
                "a.some(f) / a.every(f)",
                "a.find(f) / a.findLast(f)",
                "a.findIndex(f) / a.findLastIndex(f)",
                "a.reduce((s,x)=>s+x,0) / a.reduceRight(f,init)");
        section(text, "strings",
                "String.fromCharCode(65) / String.fromCodePoint(65)",
                "s.length / s.at(-1) / s.charAt(i)",
                "s.charCodeAt(i) / s.codePointAt(i)",
                "s.slice(i,end) / s.substring(i,end) / s.substr(i,n)",
                "s.indexOf(t,i) / s.lastIndexOf(t,i)",
                "s.includes(t,i) / s.startsWith(t,i) / s.endsWith(t,end)",
                "s.trim() / s.trimStart() / s.trimEnd()",
                "s.toLowerCase() / s.toUpperCase()",
                "s.normalize('NFC') / s.localeCompare(t,'zh')",
                "s.match('([0-9]+)') / s.matchAll('[0-9]')",
                "s.search('[A-Z]')",
                "s.split(',',3)",
                "s.replace('a','b') / s.replaceAll('a','b')",
                "s.concat(t,u) / s.repeat(3)",
                "s.padStart(4,'0') / s.padEnd(4,' ')");
        section(text, "math",
                "time()  // WorldClockSource, 1200 s/day",
                "Number.isNaN(x) / Number.isFinite(x) / Number.isInteger(x)",
                "Number.parseInt(s,radix) / Number.parseFloat(s)",
                "x.toFixed(2) / x.toExponential(2) / x.toPrecision(3) / x.toString(16)",
                "String.format('%s %.1f%%',label,x)",
                "Math.clamp(x,min,max) / Math.map(x,a,b,c,d) / Math.mod(x,m)",
                "Math.lerp(a,b,t) / Math.inverseLerp(a,b,x) / Math.smoothstep(a,b,x)",
                "Math.isClose(a,b,eps) / Math.mean(a) / Math.median(a)",
                "Number(x) / number(x) / String(x) / string(x)",
                "Math.PI / Math.E / Math.LN2 / Math.LN10",
                "Math.LOG2E / Math.LOG10E / Math.SQRT2 / Math.SQRT1_2",
                "Math.abs(x) / Math.sign(x)",
                "Math.ceil(x) / Math.floor(x) / Math.round(x) / Math.trunc(x)",
                "Math.fround(x) / Math.f16round(x)",
                "Math.max(x,y) / Math.min(x,y) / Math.sumPrecise(a)",
                "Math.random()",
                "Math.pow(x,y) / Math.sqrt(x) / Math.cbrt(x) / Math.hypot(x,y)",
                "Math.exp(x) / Math.expm1(x)",
                "Math.log(x) / Math.log1p(x) / Math.log2(x) / Math.log10(x)",
                "Math.sin(x) / Math.cos(x) / Math.tan(x)",
                "Math.asin(x) / Math.acos(x) / Math.atan(x) / Math.atan2(y,x)",
                "Math.sinh(x) / Math.cosh(x) / Math.tanh(x)",
                "Math.asinh(x) / Math.acosh(x) / Math.atanh(x)",
                "Math.clz32(x) / Math.imul(x,y)",
                "sqrt(x) / sin(x) / cos(x) / tan(x) / abs(x)",
                "ceil(x) / floor(x) / round(x) / log(x) / log10(x) / exp(x)",
                "sinf(x) / cosf(x) / rad(d) / deg(r)",
                "max(x,y) / min(x,y) / evl(x,y)",
                "let x=if(c,a,b);");
        return text.toString();
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String html() {
        var html = new StringBuilder("""
            <!doctype html><html><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>%1$s</title>
            <style>
            body{margin:auto;max-width:62rem;padding:2rem 5%%;font:16px/1.65 system-ui;color:#203441;background:#f6f8fa}
            h1,h2{color:#154f5c}a{color:#126275;margin-right:1em}article{background:white;padding:.8rem 1rem;border-bottom:1px solid #dde6eb}
            code{color:#125874;font:bold 15px/1.6 monospace;overflow-wrap:anywhere}summary{cursor:pointer}pre{white-space:pre-wrap}
            </style><h1>%1$s</h1><p>%2$s</p>
            """.formatted(escape(tr("reference")), escape(tr("guide"))));
        String api = api();
        for (Page p : PAGES)
            html.append("<details><summary>").append(escape(p.title())).append("</summary><pre>")
                .append(escape(p.body())).append("</pre></details>");
        int index = 0;
        for (String line : api.lines().toList())
            if (line.startsWith("# ")) html.append("<a href='#s").append(++index).append("'>").append(escape(line.substring(2))).append("</a>");
        index = 0;
        for (String line : api.lines().toList()) {
            if (line.startsWith("# ")) {
                html.append("<h2 id='s").append(++index).append("'>").append(escape(line.substring(2))).append("</h2>");
            } else if (!line.isBlank()) {
                String[] parts = line.split("  ", 2);
                html.append("<article><code>").append(escape(parts[0])).append("</code><br>")
                    .append(escape(parts[1])).append("</article>");
            }
        }
        return html.append("</html>").toString();
    }
}
