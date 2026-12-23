package com.teammoeg.frostedheart.content.scenario.trigger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import com.google.gson.JsonParser;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_scenario")
@PrefixGameTestTemplate(false)
public class PlayerTriggerGameTests {
    @GameTest(template = "phase0a_empty")
    public static void scriptOverrides(GameTestHelper helper) throws Exception {
        Path root = Files.createTempDirectory(Path.of("."), "trigger-test-");
        Path folder = root.resolve("player_triggers/example/chapter");
        Path override = folder.resolve("wait.json");
        Path local = root.resolve("local.json");
        var id = new ResourceLocation("example:chapter/wait");
        var pack = Map.of(id, JsonParser.parseString("{'condition':{'type':'delay','ticks':5}}"));
        try {
            Files.createDirectories(folder);
            String json = "{'name':'Hold','progress':'{seconds}s ({ticks})','condition':{'type':'delay','ticks':60}}";
            Files.writeString(override, json);
            Files.writeString(local, json);
            var loaded = PlayerTriggers.load(pack, root);
            helper.assertTrue(loaded.containsKey(new ResourceLocation("frostedheart:local")), "script root");
            var display = loaded.get(id).display(null, null, 41);
            helper.assertTrue(display.name().equals("Hold") && display.progress().orElseThrow().equals("2s (41)"),
                    "override or progress");
            Files.delete(override);
            Files.delete(local);
            var restored = PlayerTriggers.load(pack, root);
            helper.assertTrue(restored.size() == 1 && restored.get(id).name().equals(id.toString())
                    && restored.get(id).progress().isEmpty(), "removed scripts must not survive reload");
        } finally {
            Files.deleteIfExists(local);
            Files.deleteIfExists(override);
            Files.deleteIfExists(folder);
            Files.deleteIfExists(folder.getParent());
            Files.deleteIfExists(folder.getParent().getParent());
            Files.deleteIfExists(root);
        }
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty")
    public static void groupedConditions(GameTestHelper helper) {
        String choices = "{'type':'at_least','count':2,'accumulate':true,'conditions':["
                + "{'type':'interact'},{'type':'delay','ticks':4},{'type':'delay','ticks':8}]}";
        var group = PlayerTriggers.parse(JsonParser.parseString(
                "{'type':'and','conditions':[{'type':'delay','ticks':3}," + choices + "]}").getAsJsonObject());
        var first = group.bind();
        var second = group.bind();
        for (int tick = 1; tick <= 4; tick++) {
            var sample = new PlayerTriggers.Sample(null, null, tick, tick <= 2);
            helper.assertTrue(first.matches(sample) == (tick == 4), "mandatory condition or repeated interaction");
        }
        helper.assertTrue(!second.matches(new PlayerTriggers.Sample(null, null, 4, false)), "shared progress");
        helper.assertTrue(second.matches(new PlayerTriggers.Sample(null, null, 8, false)), "different pair");
        var instant = PlayerTriggers.parse(JsonParser.parseString(choices.replace("true", "false")).getAsJsonObject()).bind();
        instant.matches(new PlayerTriggers.Sample(null, null, 1, true));
        helper.assertTrue(!instant.matches(new PlayerTriggers.Sample(null, null, 4, false)), "instant mode");
        for (String count : new String[]{"0", "4", "1.5"}) {
            try {
                PlayerTriggers.parse(JsonParser.parseString(choices.replace(":2,", ":" + count + ",")).getAsJsonObject());
                helper.fail("invalid count " + count);
            } catch (com.google.gson.JsonParseException expected) {
                // Invalid definitions must be rejected during reload.
            }
        }
        helper.succeed();
    }
}
