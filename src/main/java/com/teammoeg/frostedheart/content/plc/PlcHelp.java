package com.teammoeg.frostedheart.content.plc;

import java.util.List;

/** Shared, offline PLC tutorial and language reference for players and coding assistants. */
final class PlcHelp {
    record Page(String title, String body) {}

    static final List<Page> PAGES = List.of(
        new Page("KScript 简介", """
            用 KScript 可以让 PLC 根据信号控制设备。
            可以沿用 JS 的表达式、循环和函数写法。
            用 let 或 var 声明变量，每条语句写分号。
            没有浏览器、模块、定时器或 Promise。
            在 PLC 上，PIN 负责收发，yield 控制时序。
            下一页试试用一行代码做红石反相器。"""),
        new Page("反相器接线示例", """
            可从 JEI 拖入物品，或拿起物品左键复制。右键清空。
            两格物品的顺序决定 Create 无线频道。
            为 00 和 01 选不同频道，放回手中物品。
            在脚本页输入下面这行，点「编译并应用」后点运行。
            PIN[1] = 15 - PIN[0];
            让频道 00 收到 4，频道 01 应发出 11。
            两格都为空时该 PIN 读 0，也不会发信。"""),
        new Page("PIN 信号读写", """
            每个 tick 开始时，PIN[0] 到 PIN[31] 显示收到的信号。
            写入时舍去小数，低于 0 取 0，高于 15 取 15。
            PIN[1] = 20;
            PIN[2] = PIN[1];
            第二行读到 15。遇到 yield 或脚本结束时，
            两个频道才一起发出 15。多次写入以最后一次为准。
            写 0 停发，不写则保持。也可能收到自己发的信号。
            只对 PIN 用下标读写，别替换或重排它。"""),
        new Page("yield 时序控制", """
            用 yield 可以控制两次信号变化之间的间隔。
            遇到 yield 时，各频道一起更新输出。
            yield 相当于让代码在这里暂停，等到下一个游戏刻（tick）再继续执行。
            等待期间，频道会保持当前的信号强度。
            如果连续改写同一个 PIN，接收端只能看到最后的值。
            在两次写入之间加上 yield，就能让信号持续一个游戏刻。
            PIN[1] = 15;
            yield;
            PIN[1] = 0;
            频道 01 发出一刻强度为 15 的信号，停一刻，再重复。
            每多执行一次 yield，信号就多保持一刻。
            要保持 5 刻，可以把第 2 行换成下面的循环。
            for (let i=0; i<5; i++) yield;"""),
        new Page("数据类型与赋值", """
            true 和 false 可以当数字用，true + 2 得到 3。
            typeof [] 得到 'array'，typeof null 得到 'null'。
            缺值用 null，默认值可写 x ?? 0。
            数组和对象在普通变量赋值时复制。
            let a = [2]; let b = a; b[0] = 7;
            此时 a[0] 仍是 2。要改原数组就写 a[0]。
            对象写全字段，如 {level: 7}，避免 JS 简写。"""),
        new Page("函数与数组", """
            支持 function、箭头函数和数组回调。
            let a = [PIN[0], PIN[1]];
            let sum = a.reduce((s,x) => s+x, 0);
            PIN[2] = Math.round(sum / a.length);
            也能用 for (let v of a) 遍历值。
            for (let k in a) 遍历键，索引键是字符串。
            字符串匹配用模式文本，如 'A2'.search('[0-9]')。
            完整方法和参数见下方 API 参考。"""),
        new Page("运行与单步调试", """
            点「编译并应用」后程序暂停，点「运行」开始。
            点「暂停」后输出不变，再点「运行」从原处继续。
            每点一次「步进」，程序向前走一步再停下。
            光标会跳到停下的行。草稿与已应用代码不同时，
            光标留在原处。走完一行可能要点好几次。
            重置清空变量、执行进度和全部输出并暂停。
            代码、频道与指令预算保留，点运行从头开始。"""),
        new Page("执行预算与输出时机", """
            遇到 yield 或跑完一轮，频道才会更新输出。
            一轮可能跨好几个 tick，期间输出保持不变。
            调高预算，每 tick 能多跑几步。默认 128 步，每档 8 步。
            想在循环中看到信号变化，就在写入后加 yield。
            重新应用或区块重载会重启程序并重置输出。
            复制配置包含代码和频道，不含执行预算。
            给 Agent 粘贴提示词后，补充频道与时序需求。""")
    );

    static String prompt() {
        var text = new StringBuilder("""
            你在为 Minecraft Frosted Heart 的 PLC 写 KScript。用户随后给出目标。以下是本机语言规范。
            请先明确 PIN 分工、边界值和时序，再给一段能直接粘贴的完整脚本，最后给出输入和预期输出。
            未指定的频道请标明假设。脚本上限 %d 字符。使用普通引号、显式分号、let 或 var。
            仅使用下列语言能力。不要假设有 JS 标准库全集、const、解构、展开、模板字符串、异步或外部 API。
            支持 if/else、switch/case/default、while、do/while、for、break、continue、函数与 return。
            只用直接 PIN[i] = value 写输出。不要用 PIN 作为普通数组做变更。不要依赖永久存储。
            """.formatted(Plc.codeLimit()));
        for (Page page : PAGES) text.append('\n').append(page.title).append('\n').append(page.body).append('\n');
        return text.append(API).append("\n用户需求（请在此补充输入、输出、触发条件和持续 tick 数）\n").toString();
    }

    private static final String API = """

        # PLC 与语句
        PIN[i] = 15 - PIN[0];  读写 0 到 31 号频道。PIN.length 为 32。写入截断到整数并限制在 0 到 15。
        yield; / yield x;  更新输出，下一 tick 从这里继续。写上 x 也不会改变输出强度。
        return; / return x;  离开函数。在函数外使用时更新输出，下一 tick 从头开始。
        let x=1; var y=2;  let 按块限定，var 可跨块。用单引号或双引号写字符串。
        if (x) y=1; else y=0;  条件分支。0、空串、null、NaN 为假。
        switch(x){case 1: y=2; break; default: y=0;}  多路分支。省略 break 可继续执行。
        for(let i=0;i<4;i++) PIN[i]=0;  计数循环。break 退出，continue 进入下一轮。
        for(let v of a) y+=v; / for(let k in o) y+=o[k];  按值或按键遍历。
        while(x>0) x--; / do { x++; } while(x<4);  前测和后测循环。
        function f(x){return x+1;} / let g=x=>x+1;  函数声明和箭头函数。用 f(2) 调用。
        let f=function(x){return x;};  函数表达式。允许在脚本函数里 yield。

        # 运算符与表达式
        (a+b)*c / (a=1,b=2)  括号分组。逗号从左到右求值，返回末项。
        o.x / o[k] / a[i] / f(x)  属性、动态键、数组下标及调用。字面量如 {x:1} 和 [1,2]。
        o?.x / o?.[k] / f?.(x)  可选访问或调用。空值时得到 null。
        ++i / --i / i++ / i--  前置返回新值，后置返回旧值。用于变量或可写属性。
        +x / -x / !x / ~x  转数字、取负、逻辑非、32 位按位取反。
        typeof x / void f() / delete o.x  返回类型名、求值后返回 null、删除属性。删除数组项留下空位。
        a ** b  乘方，右结合。负底数写 (-2) ** 2。
        a*b / a/b / a%b  乘、除、余数。除法保留小数。
        a+b / a-b  加、减。遇字符串可拼接，先 Number(s) 可避免拼接。
        x << n / x >> n / x >>> n  32 位左移、有符号右移、零填充右移。
        a < b / a <= b / a > b / a >= b  小于、小于等于、大于、大于等于。两个字符串按字典序比较。
        k in o / i in a  判断属性或索引是否存在。空位与存有 null 的项不同。
        a instanceof Array  检查内建类型。Object 包括对象和数组，Function 检查函数。原始值用 typeof。
        a == b / a != b / a === b / a !== b  相等、不等及其严格版本。严格比较区分数与串，布尔也是数字。
        a & b / a ^ b / a | b  32 位按位与、异或、或。异或不能用于乘方。
        a && b / a || b / a ?? b  短路并返回操作数。分别在 a 为真、假、空值时取 b。0 ?? 7 得 0。
        test ? x : y  按条件只计算一个分支。例 PIN[1] = PIN[0] >= 8 ? 15 : 0;
        x = y  赋值。普通数组和对象按值复制，避免依赖 JS 引用共享。
        x += y / x -= y / x *= y / x /= y / x %= y / x **= y  计算后写回，如 x += 2 等效于 x = x + 2。
        x &= y / x ^= y / x |= y / x <<= y / x >>= y / x >>>= y  按对应位运算写回。
        x &&= y / x ||= y / x ??= y  只在 x 为真、假、空值时分别求值并写回 y。

        # 数组 · a 是普通数组，end 不含在范围内
        Array.isArray(x) / Array.of(1,2)  判断数组，或用列出的值创建数组。
        Array.from(s) / Array.from(a, x=>x*2)  字符串按码点拆分，数组可带映射函数。
        a.length / a.at(-1)  长度和末项。负索引请用 at。写 length 可截短或扩展普通数组。
        a.push(x,y) / a.unshift(x,y)  在末尾或开头插入，返回新长度。
        a.pop() / a.shift() / a.clear()  删除并返回末项、首项，或清空数组。
        a.splice(i,n,x,y)  从 i 起删除 n 项并插入 x、y，返回被删项。可省略插入项。
        a.slice(i,end) / a.concat(b,x)  返回截取或拼接后的新数组，支持负边界。
        a.indexOf(x,i) / a.lastIndexOf(x,i) / a.includes(x,i)  从可选位置 i 向前或向后查找。前两者找不到返回 -1，后者判断包含。
        a.join(',') / a.flat(2)  用分隔符连接，或展开指定层数，默认一层。
        a.copyWithin(i,start,end) / a.fill(x,start,end)  原地复制区间到 i，或填充区间。省略 end 到末尾。
        a.reverse() / a.sort() / a.sort((x,y)=>x-y)  原地反转、按文本排序、按数值升序排序。
        a.map(x=>x*2) / a.filter(x=>x>0)  返回映射或筛选结果。回调可接收 (值,索引,数组)。
        a.flatMap(x=>[x,x]) / a.forEach(f)  映射后展开一层，或逐项执行回调。
        a.some(f) / a.every(f)  判断至少一个或全部满足条件，提前短路。
        a.find(f) / a.findLast(f)  返回首个或末个满足条件的值，未找到返回 null。
        a.findIndex(f) / a.findLastIndex(f)  返回首个或末个匹配下标，未找到返回 -1。
        a.reduce((s,x)=>s+x,0) / a.reduceRight(f,init)  从左或右累计。回调接收累积值、项、索引和数组。空数组请传初值。

        # 字符串 · s 为字符串，方法返回新值
        String.fromCharCode(65) / String.fromCodePoint(65)  从 UTF-16 编码单元或 Unicode 码点构造字符串，可传多个数。
        s.length / s.at(-1) / s.charAt(i)  UTF-16 长度、末字符、指定位置字符。
        s.charCodeAt(i) / s.codePointAt(i)  读取编码单元或完整码点。
        s.slice(i,end) / s.substring(i,end) / s.substr(i,n)  截取。slice 支持负边界，substring 会交换反向边界，substr 的第二参数是长度。
        s.indexOf(t,i) / s.lastIndexOf(t,i)  从可选位置查找子串的首个或末个位置，找不到返回 -1。
        s.includes(t,i) / s.startsWith(t,i) / s.endsWith(t,end)  判断包含、指定起点的前缀或指定终点的后缀。第二参数可选。
        s.trim() / s.trimStart() / s.trimEnd()  清除两端、开头或末尾的空白。
        s.toLowerCase() / s.toUpperCase()  转小写或大写。
        s.normalize('NFC') / s.localeCompare(t,'zh')  Unicode 规范化，或按语言比较并返回负数、零或正数。
        s.match('([0-9]+)') / s.matchAll('[0-9]')  Java 正则模式字符串。首个匹配的完整文本和捕获组构成数组，未命中为 null。后者返回所有组数组。
        s.search('[A-Z]')  正则首次命中位置，未命中为 -1。不支持 JS 的正则字面量。
        s.split(',',3)  按字面分隔符拆分，最多 3 段。拼回去用数组的 join。
        s.replace('a','b') / s.replaceAll('a','b')  字面替换首次或全部匹配，不解析正则或回调。
        s.concat(t,u) / s.repeat(3)  拼接多个值，或重复指定次数。
        s.padStart(4,'0') / s.padEnd(4,' ')  左补或右补到指定长度，默认填空格。

        # 数值与数学函数 · 三角函数使用弧度
        Number(x) / number(x) / String(x) / string(x)  显式转数字或文本。可用 null、NaN、Infinity、true、false。
        Math.PI / Math.E / Math.LN2 / Math.LN10  圆周率、自然常数、2 和 10 的自然对数。
        Math.LOG2E / Math.LOG10E / Math.SQRT2 / Math.SQRT1_2  e 的二进制和十进制对数、2 和 1/2 的平方根。
        Math.abs(x) / Math.sign(x)  绝对值和符号。
        Math.ceil(x) / Math.floor(x) / Math.round(x) / Math.trunc(x)  向上、向下、最近整数和向零取整。
        Math.fround(x) / Math.f16round(x)  舍入到单精度或半精度。
        Math.max(x,y) / Math.min(x,y) / Math.sumPrecise(a)  多参数最大值、最小值，或对数字数组精确求和。
        Math.random()  返回大于等于 0 且小于 1 的随机数。
        Math.pow(x,y) / Math.sqrt(x) / Math.cbrt(x) / Math.hypot(x,y)  乘方、平方根、立方根、多参数平方和的平方根。
        Math.exp(x) / Math.expm1(x)  e 的 x 次方，或该值减 1。
        Math.log(x) / Math.log1p(x) / Math.log2(x) / Math.log10(x)  自然对数、1+x 的自然对数、以 2 或 10 为底的对数。
        Math.sin(x) / Math.cos(x) / Math.tan(x)  正弦、余弦、正切。
        Math.asin(x) / Math.acos(x) / Math.atan(x) / Math.atan2(y,x)  反三角函数及按象限求方向角。
        Math.sinh(x) / Math.cosh(x) / Math.tanh(x)  双曲正弦、余弦、正切。
        Math.asinh(x) / Math.acosh(x) / Math.atanh(x)  对应的反双曲函数。
        Math.clz32(x) / Math.imul(x,y)  32 位前导零数和 32 位整数乘法。
        sqrt(x) / sin(x) / cos(x) / tan(x) / abs(x)  对应 Math 同名方法。
        ceil(x) / floor(x) / round(x) / log(x) / log10(x) / exp(x)  单参数数学函数。
        sinf(x) / cosf(x) / rad(d) / deg(r)  快速正弦、余弦、度转弧度、弧度转度。
        max(x,y) / min(x,y) / evl(x,y)  两数最大、最小。evl 在 x 非有限数时返回 y。
        let x=if(c,a,b);  数值函数，c 大于 0 取 a，否则取 b。需要短路时写 c ? a : b。
        """;

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String html() {
        var html = new StringBuilder("""
            <!doctype html><html lang="zh-CN"><meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <title>PLC · KScript 参考</title>
            <style>
            body{margin:auto;max-width:62rem;padding:2rem 5%;font:16px/1.65 system-ui;color:#203441;background:#f6f8fa}
            h1,h2{color:#154f5c}a{color:#126275;margin-right:1em}article{background:white;padding:.8rem 1rem;border-bottom:1px solid #dde6eb}
            code{color:#125874;font:bold 15px/1.6 monospace;overflow-wrap:anywhere}summary{cursor:pointer}pre{white-space:pre-wrap}
            </style><h1>PLC · KScript 参考</h1><p>离线手册 · 用 Ctrl+F 查找方法。示例中的斜杠分隔不同写法。</p>
            """);
        for (Page p : PAGES)
            html.append("<details><summary>").append(escape(p.title)).append("</summary><pre>")
                .append(escape(p.body)).append("</pre></details>");
        int index = 0;
        for (String line : API.lines().toList())
            if (line.startsWith("# ")) html.append("<a href='#s").append(++index).append("'>").append(escape(line.substring(2))).append("</a>");
        index = 0;
        for (String line : API.lines().toList()) {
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
