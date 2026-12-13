package com.teammoeg.frostedheart.compat.create;

import com.simibubi.create.foundation.ponder.PonderRegistrationHelper;
import com.simibubi.create.foundation.ponder.PonderWorld;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;
import com.simibubi.create.foundation.ponder.SceneBuilder;
import com.simibubi.create.foundation.ponder.SceneBuildingUtil;
import com.simibubi.create.foundation.ponder.element.InputWindowElement;
import com.simibubi.create.foundation.utility.Pointing;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan;
import com.teammoeg.frostedheart.content.assembly.AssemblyTableBlock;
import com.teammoeg.frostedheart.content.assembly.AssemblyTableEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Ponder example using the live bronze wheel recipe and the table's normal workpiece renderer. */
public final class AssemblyScene {
    private static final BlockPos CENTER = new BlockPos(2, 1, 2);
    private static final Vec3 HUB = Vec3.atBottomCenterOf(CENTER.above()).add(0, .18, 0);

    private AssemblyScene() {}

    public static void register() {
        new PonderRegistrationHelper("frostedheart").addStoryBoard(FHBlocks.ASSEMBLY_TABLE,
                "hand_assembly", AssemblyScene::wheel);
    }

    /** Schematic worlds wrap a paused client level. Follow the scene clock, including seeks. */
    public static long time(Level level) {
        return level instanceof PonderWorld world && world.scene != null ? world.scene.getCurrentTime() : level.getGameTime();
    }

    private static void wheel(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("hand_assembly", "Assembling a bronze flywheel");
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(8);
        for (int i = 0; i < 9; i++) {
            scene.world.showSection(util.select.position(CENTER.offset(AssemblyTableBlock.offset(i))), Direction.DOWN);
            scene.idle(3);
        }
        scene.overlay.showText(55).text("Lay nine tables in a flat 3 by 3 square.").pointAt(HUB);
        scene.idle(65);
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var recipes = level.getRecipeManager();
        for (var entry : recipes.getAllRecipesFor(AssemblyPlan.TYPE.get().type())) {
            var plan = entry.getData();
            var recipe = recipes.byKey(plan.mechanical()).orElse(null);
            if (recipe == null || !plan.covers(recipe)) continue;
            var wheel = recipe.getResultItem(level.registryAccess());
            if (!SteamTrial.WHEEL.equals(BuiltInRegistries.ITEM.getKey(wheel.getItem()))) continue;
            if (recipe.getIngredients().stream().anyMatch(input -> !input.isEmpty() && input.getItems().length == 0)) continue;
            var state = new CompoundTag();
            state.putString("Route", entry.getId().toString());
            state.putUUID("Team", new UUID(0, 0));
            var parts = new ListTag();
            state.put("Parts", parts);
            for (var stage : plan.stages()) {
                // Demonstrate a rear part so the control bubble sits outside the workpiece.
                var ordered = new java.util.ArrayList<>(stage.parts());
                if (stage.at(7) != null) java.util.Collections.rotate(ordered, -ordered.indexOf(stage.at(7)));
                var first = ordered.get(0);
                var at = HUB.add(Vec3.atLowerCornerOf(AssemblyTableBlock.offset(first.slot()))).add(0, .12, 0);
                var material = recipe.getIngredients().get(first.cell()).getItems()[0];
                scene.addKeyframe();
                scene.overlay.showText(60).text(switch (stage.name()) {
                    case "hub" -> "Place a bronze ingot in the center for the hub.";
                    case "spokes" -> "Fit eight cast iron rods around the hub as spokes.";
                    case "rim" -> "Hammer eight bronze plates into the rim.";
                    default -> "Reinforce the rim with four more bronze plates.";
                }).independent(5);
                scene.idle(12);
                controls(scene, at, material);
                int start = parts.size();
                for (var part : ordered) {
                    var tag = recipe.getIngredients().get(part.cell()).getItems()[0].save(new CompoundTag());
                    tag.putInt("Cell", part.cell());
                    parts.add(tag);
                    display(scene, state);
                    scene.idle(3);
                }
                scene.idle(47);
                if (stage == plan.stages().get(0))
                    scene.overlay.showText(75).text("Right-click the part with the hammer, then the wrench.").independent(5);
                for (int i = 0; i < first.tools().size(); i++) {
                    controls(scene, at, first.tools().get(i).icon());
                    scene.idle(12);
                    parts.getCompound(start).putInt("Steps", i + 1);
                    state.putInt("LastCell", first.cell());
                    display(scene, state);
                    scene.idle(26);
                }
                for (int i = 1; i < ordered.size(); i++) {
                    var part = ordered.get(i);
                    parts.getCompound(start + i).putInt("Steps", part.tools().size());
                    state.putInt("LastCell", part.cell());
                    display(scene, state);
                    scene.idle(5);
                }
                scene.idle(12);
            }
            var finished = new CompoundTag();
            finished.put("Output", wheel.save(new CompoundTag()));
            display(scene, finished);
            scene.addKeyframe();
            scene.overlay.showText(65).text("Right-click the center with an empty hand to collect the wheel.").independent(5);
            scene.idle(20);
            controls(scene, HUB.add(0, .52, 0), ItemStack.EMPTY);
            scene.idle(30);
            display(scene, new CompoundTag());
            scene.idle(24);
            scene.markAsFinished();
            return;
        }
    }

    /** Each instruction owns a snapshot so rewinding the scene restores the same loose and fitted parts. */
    private static void display(SceneBuilder scene, CompoundTag state) {
        var snapshot = state.copy();
        scene.world.modifyBlockEntity(CENTER, AssemblyTableEntity.class, table -> {
            snapshot.putLong("LastAction", time(table.getLevel()));
            table.load(snapshot);
        });
    }

    private static void controls(SceneBuilder scene, Vec3 at, ItemStack item) {
        scene.overlay.showControls(new InputWindowElement(at, Pointing.DOWN).rightClick().withItem(item), 28);
    }
}
