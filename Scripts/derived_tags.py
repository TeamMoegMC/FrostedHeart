#!/usr/bin/env python3
"""从模组数据生成派生标签。 / Generates tags derived from the mod's own data.

Nutrition: a food belongs to a channel when that channel is at least a quarter of its static diet value. Written to
src/main/resources/data/frostedheart/tags/items/nutrition/{carbohydrate,protein,vegetable,fat}.json.

Plants: every block with plant temperature data, except ground and animal blocks that only carry the data for
spreading or growth, and the saplings a player plants, which become cultivated saplings with their own temperatures in
data/frostedheart/cultivated_trees. Written to src/main/resources/data/frostedheart/tags/blocks/plant_temperature.json.

Items or blocks from mods other than Minecraft and Frosted Heart are optional entries, so a pack without that mod
still loads. Run it after changing the diet values or the plant temperature data, whether datagen wrote them to
src/generated/resources or they were written by hand in src/main/resources; NutritionTagGameTests and
PlantTemperatureTagGameTests fail when the tags and the loaded data disagree.

    python3 Scripts/derived_tags.py
"""
import glob
import json
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RECIPES = [os.path.join(ROOT, folder, "data/frostedheart/recipes") for folder in ("src/generated/resources", "src/main/resources")]
TAGS = os.path.join(ROOT, "src/main/resources/data/frostedheart/tags")
TREES = os.path.join(ROOT, "src/main/resources/data/frostedheart/cultivated_trees/*.json")
CHANNELS = ("carbohydrate", "protein", "vegetable", "fat")
SHARE = 0.25
REQUIRED_NAMESPACES = {"minecraft", "frostedheart"}
# Kept in step with PlantTemperatureTagGameTests.NOT_PLANTS.
NOT_PLANTS = {"minecraft:grass_block", "minecraft:netherrack", "minecraft:crimson_nylium", "minecraft:warped_nylium",
              "minecraft:rooted_dirt", "caupona:snail_bait", "caupona:snail_block"}


def entries(ids):
    return [i if i.split(":")[0] in REQUIRED_NAMESPACES else {"id": i, "required": False} for i in sorted(set(ids))]


def write(path, ids):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump({"replace": False, "values": entries(ids)}, f, indent=2)
        f.write("\n")
    print(os.path.relpath(path, ROOT), len(set(ids)))


def recipes(folder):
    for root in RECIPES:
        for path in sorted(glob.glob(os.path.join(root, folder, "**", "*.json"), recursive=True)):
            with open(path, encoding="utf-8") as f:
                yield json.load(f)


def nutrition():
    members = {channel: [] for channel in CHANNELS}
    for recipe in recipes("diet_value"):
        group = recipe.get("group", {})
        values = {channel: float(group.get(channel, 0)) for channel in CHANNELS}
        total = sum(values.values())
        if total <= 0:
            continue
        for channel in CHANNELS:
            if values[channel] / total >= SHARE:
                members[channel].append(recipe["item"])
    for channel, items in members.items():
        write(os.path.join(TAGS, "items", "nutrition", channel + ".json"), items)


def plants():
    blocks = [recipe["block"] for recipe in recipes("plant_temperature") if recipe["block"] not in NOT_PLANTS]
    blocks += ["frostedheart:cultivated_%s_sapling" % os.path.basename(path)[:-5] for path in glob.glob(TREES)]
    write(os.path.join(TAGS, "blocks", "plant_temperature.json"), blocks)


if __name__ == "__main__":
    nutrition()
    plants()
