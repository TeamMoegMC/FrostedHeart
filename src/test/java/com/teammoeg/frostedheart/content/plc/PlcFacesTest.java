package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.*;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import java.util.List;

public final class PlcFacesTest implements ScriptEnvironment {
    final PlcFaces faces = new PlcFaces();
    final CompoundTag globals = new CompoundTag();
    PlcFacesTest other;
    long tick;
    int reads;
    public CompoundTag getExecutionData() { return globals; }
    public Tag call(String name, List<Tag> args) {
        return faces.call(name, args, tick, face -> {
            reads++;
            return other == null ? null : other.faces.output(face.getOpposite(), tick);
        });
    }
    String run(String code) {
        var result = ScriptProgram.compile(code).run(this, 128);
        faces.commit(tick);
        return result.value().map(ScriptValues::text).orElse("");
    }
    public static void main(String[] args) {
        var display = new PlcFacesTest();
        var notifications = new java.util.ArrayList<Direction>();
        display.run("write('up', 'A'); write('down', '');");
        display.tick++;
        display.faces.refreshLinks(notifications::add);
        assert notifications.equals(List.of(Direction.UP));
        notifications.clear();
        display.run("write('up', 'B'); write('up', 'A');");
        display.tick++;
        display.faces.refreshLinks(notifications::add);
        assert notifications.isEmpty();
        display.run("write('up', 'B');");
        display.tick++;
        display.faces.refreshLinks(notifications::add);
        assert notifications.equals(List.of(Direction.UP));
        notifications.clear();
        display.faces.reset();
        display.faces.refreshLinks(notifications::add);
        display.faces.refreshLinks(notifications::add);
        assert notifications.equals(List.of(Direction.UP));

        var a = new PlcFacesTest();
        var b = new PlcFacesTest();
        a.other = b;
        b.other = a;
        for (Direction d : Direction.values()) a.run("write('" + d.getName() + "', '" + d.getName() + "');");
        assert b.run("return read('west');").isEmpty();
        a.tick = b.tick = 1;
        for (Direction d : Direction.values())
            assert b.run("return read('" + d.getName() + "');").equals(d.getOpposite().getName());
        b.faces.receive(Direction.WEST, "link", 1);

        assert b.run("write('west', 42); return read('west');").equals("east");
        assert b.reads == 7;
        a.tick = b.tick = 2;
        assert b.run("return read('west');").equals("east");
        var remote = new PlcFacesTest();
        remote.faces.receive(Direction.UP, "link", 0);
        assert remote.run("return read('up');").isEmpty();
        remote.tick++;
        assert remote.run("return read('up');").equals("link");
        remote.other = new PlcFacesTest();
        remote.tick++;
        assert remote.run("return read('up');").isEmpty();
        remote.other = null;
        remote.tick++;
        assert remote.run("return read('up');").equals("link");
        assert a.run("return read('east');").equals("42");
        var script = ScriptProgram.compile("write('east','first'); write('east','last'); yield;");
        var result = script.run(a, 1);
        assert result.status() == ScriptProgram.Status.EXHAUSTED;
        a.tick = b.tick = 3;
        assert b.run("return read('west');").equals("east");
        assert script.run(a, 10, result.continuation()).status() == ScriptProgram.Status.YIELDED;
        a.faces.commit(3);
        assert a.faces.output(Direction.EAST, 3).equals("east");
        assert a.faces.output(Direction.EAST, 4).equals("last");
        a.faces.reset();
        assert a.faces.output(Direction.EAST, 4).isEmpty();
        assert PlcFaces.bounded("😀".repeat(200)).equals("😀".repeat(128));
        assert PlcFaces.bounded("a\nb\nc\nd\ne\nf\ng").equals("a\nb\nc\nd\ne\nf");
        System.out.println("PLC face checks passed");
    }
}
