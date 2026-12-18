package com.teammoeg.chorda.kscript;

import net.minecraft.nbt.CompoundTag;

public final class ScriptFunctionsTest {
    private static void check(String code, String expected) {
        var data = new CompoundTag();
        var program = ScriptProgram.compile(code);
        var result = program.run(() -> data, 1);
        var values = new java.util.ArrayList<String>();
        for (int i = 0; i < 5000; i++) {
            if (result.executed() > 1) throw new AssertionError("budget");
            result.value().ifPresent(v -> values.add(ScriptValues.text(v)));
            if (result.finished()) break;
            result = program.run(() -> data, 1, result.continuation());
        }
        if (!result.finished() || !String.join("/", values).equals(expected))
            throw new AssertionError(code + " => " + values + " " + data);
    }

    public static void main(String[] args) {
        check("function fact(n){ if(n < 2) return 1; return n * fact(n-1); } return fact(6);", "720");
        check("function make(n){return x => {n += x; return n;};} f=make(3); return [f(2),f(4)];", "5,9");
        check("let f = (a,b) => a+b; return f(1,2);", "3");
        check("let f = () => 8; return f();", "8");
        check("a=[]; function f(){yield 3; return 5;} return [a.push(1),f(),a.length];", "3/1,5,1");
        check("return [1,2,3].map(x=>x*2).filter(x=>x>2).reduce((a,b)=>a+b,0);", "10");
        check("return [1,2].map(x=>{yield x; return x+1;});", "1/2/2,3");
        check("sum=0; a=[1,2,3]; a.forEach(n=>{sum+=n;}); return sum;", "6");
        check("let a=9; function f(a){let x=3; return a+x;} return [f(2),a,typeof(x)];", "5,9,null");
        check("n=0; function idx(){n++; yield n; return 0;} a=[7]; a[idx()]+=2; return [n,a[0]];", "1/1,9");
        check("a=[0,0]; function put(i){a[i]=i+3;} put(1); return a;", "0,4");
        check("return [1,2,3].reduce((sum,x)=>sum+x);", "6");
        check("function apply(f,x){return f(x);} return apply(x=>x+1,4);", "5");
        System.out.println("Function checks passed");
    }
}
