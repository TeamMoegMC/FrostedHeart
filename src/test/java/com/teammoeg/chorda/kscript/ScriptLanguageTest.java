package com.teammoeg.chorda.kscript;

import net.minecraft.nbt.CompoundTag;

public final class ScriptLanguageTest {
    private static void check(String source, String expected) {
        var program = ScriptProgram.compile(source);
        var globals = new CompoundTag();
        ScriptEnvironment env = () -> globals;
        var result = program.run(env, 1);
        for (int i = 0; i < 3000 && !result.finished(); i++) {
            var continuation = result.continuation();
            if (result.status() == ScriptProgram.Status.YIELDED)
                continuation = program.restore(continuation.save(), env);
            result = program.run(env, 1, continuation);
        }
        String actual = result.value().map(ScriptValues::text).orElse("no result");
        if (!result.finished() || !actual.equals(expected))
            throw new AssertionError(source + " => " + actual + ", expected " + expected);
    }

    public static void main(String[] args) {
        check("/* test\n block */ return [0xFf,0XA,2**3**2,2^3,~0,1|2&4,1+2<<2,-1>>>0];", "255,10,512,1,-1,1,12,4294967295");
        check("let a=3,b=2; a**=b; a<<=2; a>>=1; a|=1; a^=2; a&=31; a>>>=1; return a;", "8");
        check("a=1; b=c=2; return [a++,++a,a--,--a,(b+=2,c*=2,b+c),1?3:4];", "1,3,3,1,8,3");
        check("i=0; a=null; a?.[i++]; a??=5; a||=++i; a&&=3; return [i,a,0??1,typeof a,void 2];", "0,3,0,number,");
        check("let x=5; {let x=2; {var y=x+1; yield x;} x++;} return [x,y];", "5,3");
        check("let f=[]; for(let i=0;i<3;i++){f.push(()=>i);} return [f[0](),f[1](),f[2]()];", "0,1,2");
        check("let x=7; for(let i=0;i<3;i++){let x=i; if(i==0)continue; if(i==1)break;} return x;", "7");
        check("let obj={a:1,b:2}; let sum=0; for(let k in obj){yield k; sum+=obj[k];} delete obj.a; return [sum,'a' in obj];", "3,0");
        check("i=0; a=[7]; function f(){yield 5;return 3;} a[i++] += f(); return [a[0],i];", "10,1");
        check("a=[1,,3]; a[4]=5; delete a[0]; s=''; for(let key in a)s+=key; return [s,a.length,1 in a,a instanceof Array];","24,5,0,1");
        check("a=[2,3,4]; return [a.some(x=>x>3),a.every(x=>x>1),a.find(x=>x>2),a.findLast(x=>x>2),a.findIndex(x=>x==4),a.findLastIndex(x=>x<4)];","1,1,3,4,2,1");
        check("return [1,2,3].reduceRight((a,b)=>a-b);","0");
        check("return [1,[2,[3]]].flat(2).flatMap(v=>[v,v]).copyWithin(0,4);","3,3,2,2,3,3");
        check("return [2,10,1].sort((a,b)=>{yield a; return a-b;});","1,2,10");
        check("return [Array.isArray([]),Array.from('🙂a').length,String.fromCharCode(65),String.fromCodePoint(0x1f642)];","1,2,A,🙂");
        check("return ['abc'.search('b'),'abc'.match('(b)')[1],'aba'.matchAll('a').length,'a'.localeCompare('a'),'é'.normalize()];","1,b,2,0,é");
        check("return [Math.round(-1.5),Math.imul(0xffffffff,5),Math.clz32(1),Math.hypot(3,4),Math.max(2,4,1),Math.cos(Math.PI)];","-1,-5,31,5,4,-1");
        check("return ['\\x41','\\u96ea','\\u{1F642}',Math.f16round(1.5),Math.sumPrecise([1e20,1,-1e20])];", "A,雪,🙂,1.5,1");
        check("obj={}; n=0; obj.missing?.(n++); return [n, (null??1)||2, max(2,3)**2+1-missing];", "0,1,10");
        for (String bad : new String[]{"a ?? b || c;", "a && b ?? c;", "-2 ** 2;", "a?.b = 3;", "/* missing end"}) {
            try {
                ScriptProgram.compile(bad);
                throw new AssertionError("accepted " + bad);
            } catch (IllegalArgumentException | com.teammoeg.chorda.util.parsereader.ParseReaderException expected) { }
        }
        check("return Array.from([1,2],(v,i)=>{yield v;return v+i;});","1,3");
        System.out.println("KS language checks passed");
    }
}
