package com.teammoeg.frostedheart.content.scenario.parser;

import com.teammoeg.frostedheart.content.scenario.npc.NpcBlock;
import java.util.*;

/** Check literal NPC references at load time, before a malformed command can display half a cast. */
final class NpcSyntax {
    private enum Kind { OBJECT, SLOT, ACTOR }
    private final Map<String, Kind> names = new HashMap<>();
    private NpcBlock block;
    private boolean pending;
    private boolean scene;

    static void check(List<NodeInfo> nodes, Map<String, Integer> labels) {
        NpcSyntax syntax = null;
        for (var info : nodes) {
            if (info.node() instanceof CommandNode cmd && cmd.command.startsWith("npc")) {
                if (syntax == null) syntax = new NpcSyntax();
                try {
                    syntax.accept(cmd.command, cmd.params, labels);
                } catch (IllegalArgumentException ex) {
                    throw info.state().generateException(ex.getMessage());
                }
            } else if (syntax != null && syntax.scene && info.node() instanceof CommandNode cmd
                    && cmd.command.equals("wt")) {
                throw info.state().generateException("End the NPC scene before @wt");
            } else if (syntax != null && syntax.block != null) {
                throw info.state().generateException("Only NPC actions allowed inside @npcBlock");
            }
        }
        if (syntax != null && syntax.block != null)
            throw nodes.get(nodes.size() - 1).state().generateException("Missing @npcPlay");
        if (syntax != null && syntax.scene)
            throw nodes.get(nodes.size() - 1).state().generateException("Missing @npcEnd");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new IllegalArgumentException(message);
    }

    private void reference(String name, Kind kind) {
        check(name != null && names.containsKey(name) && (kind == null || names.get(name) == kind),
                "Missing or incompatible NPC reference: " + name);
    }

    private void accept(String command, Map<String, String> args, Map<String, Integer> labels) {
        if (block != null) {
            if (command.equals("npcplay")) {
                block.checkComplete();
                block = null;
                pending = "0".equals(args.get("wait"));
                return;
            }
            check(NpcBlock.ACTIONS.contains(command), "Expected an action or @npcPlay");
            block.add(command, args);
            if (args.containsKey("who")) reference(args.get("who"), Kind.ACTOR);
            if (args.containsKey("to")) reference(args.get("to"), Kind.SLOT);
            if (args.containsKey("source")) reference(args.get("source"), null);
            if (args.containsKey("other")) reference(args.get("other"), Kind.ACTOR);
            if (args.containsKey("target")) reference(args.get("target"), command.equals("npcaction") ? Kind.OBJECT : null);
            return;
        }
        if (command.equals("npcbegin")) {
            check("current".equals(args.getOrDefault("site", "current")), "Unsupported NPC site");
            for (String key : List.of("fail", "skip"))
                if (args.containsKey(key)) check(labels.containsKey(args.get(key)), "Missing NPC label " + args.get(key));
            names.clear();
            pending = false;
            scene = true;
            return;
        }
        if (command.equals("npcend")) {
            scene = pending = false;
            names.clear();
            return;
        }
        check(scene, "Missing @npcBegin");
        switch (command) {
            case "npcpoint", "npccast" -> {
                String id = args.get("id");
                check(id != null && !id.isBlank() && !names.containsKey(id), "Missing or duplicate NPC name: " + id);
                if (command.equals("npccast")) {
                    reference(args.get("spawn"), Kind.SLOT);
                    reference(args.get("face"), null);
                    names.put(id, Kind.ACTOR);
                } else {
                    check(List.of("from", "block", "slot").stream().filter(args::containsKey).count() == 1,
                            "Expected one of from, block, slot for " + id);
                    Kind kind = args.containsKey("slot") ? Kind.SLOT : Kind.OBJECT;
                    if (kind == Kind.SLOT || args.containsKey("near"))
                        reference(args.get("near"), "entrance".equals(args.get("slot")) || "partner".equals(args.get("slot")) ? Kind.SLOT : Kind.OBJECT);
                    if (args.containsKey("fallback")) reference(args.get("fallback"), kind);
                    names.put(id, kind);
                }
            }
            case "npcblock" -> {
                check(!pending, "Use @npcWait before another block");
                block = new NpcBlock();
            }
            case "npcwait" -> {
                check(pending, "No asynchronous NPC block");
                pending = false;
            }
            default -> throw new IllegalArgumentException("Unexpected @" + command);
        }
    }
}
