package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.frostedheart.bootstrap.reference.FHSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.registries.ForgeRegistries;

/** Defines the settings for the registered bolt-action rifle in the existing FH configs. */
public final class GreyboxConfig {
    private static final String RIFLE = "frostedheart:bolt_action_rifle";
    public static final float DEFAULT_SCALE = 2.8F;
    public static final float DEFAULT_CROSSHAIR_THRESHOLD = .08F;

    private GreyboxConfig() {}

    /** World-specific gameplay settings. Time values count server ticks from the action start. */
    public static final class Rifle {
        public final ForgeConfigSpec.IntValue reloadTicks;
        public final ForgeConfigSpec.IntValue feedTicks;
        public final ForgeConfigSpec.IntValue cycleTicks;
        public final ForgeConfigSpec.IntValue capacity;
        public final ForgeConfigSpec.IntValue range;
        public final ForgeConfigSpec.DoubleValue damage;
        public final ForgeConfigSpec.ConfigValue<String> supplyItem;
        public final ForgeConfigSpec.ConfigValue<String> shotSound;
        public final ForgeConfigSpec.ConfigValue<String> cycleSound;
        public final ForgeConfigSpec.ConfigValue<String> refillSound;

        public Rifle(ForgeConfigSpec.Builder b) {
            b.push("firearms").push(RIFLE);
            reloadTicks = b.comment("Total reload duration in server ticks.")
                    .defineInRange("reloadTicks", GreyboxActions.REPLENISH_TICKS, 1, 1200);
            feedTicks = b.comment("Ticks from reload start to ammunition transfer. Capped by reloadTicks.")
                    .defineInRange("feedTicks", GreyboxActions.REPLENISH_TICKS, 1, 1200);
            cycleTicks = b.defineInRange("cycleTicks", GreyboxActions.CYCLE_TICKS, 1, 1200);
            capacity = b.defineInRange("capacity", GreyboxItem.Profile.MANUAL.capacity, 1, 64);
            range = b.comment("Maximum hit range in blocks.").defineInRange("range", GreyboxHit.MAX_BLOCKS, 1, 128);
            damage = b.comment("Damage in health points.").defineInRange("damage", GreyboxHit.DAMAGE, 0.0, 2048.0);
            supplyItem = id(b, "supplyItem", "minecraft:iron_nugget");
            shotSound = id(b, "shotSound", "frostedheart:rifle_shot");
            cycleSound = id(b, "cycleSound", "frostedheart:rifle_cycle");
            refillSound = id(b, "refillSound", "minecraft:item.crossbow.loading_end");
            b.pop(2);
        }

        /** Resolves supply and timing once at the start of a reload. */
        Reload reload() {
            int total = reloadTicks.get();
            Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(supplyItem.get()));
            return new Reload(total, Math.min(total, feedTicks.get()), item == null || item == Items.AIR ? Items.IRON_NUGGET : item,
                    sound(refillSound, SoundEvents.CROSSBOW_LOADING_END));
        }

        SoundEvent shotSound() { return sound(shotSound, FHSoundEvents.RIFLE_SHOT.get()); }
        SoundEvent cycleSound() { return sound(cycleSound, FHSoundEvents.RIFLE_CYCLE.get()); }
    }

    /** Client settings for the first-person rifle. The scale is relative to the authored hand contacts. */
    public static final class View {
        public final ForgeConfigSpec.DoubleValue scale;
        public final ForgeConfigSpec.DoubleValue crosshairThreshold;

        public View(ForgeConfigSpec.Builder b) {
            b.push("firearms").push(RIFLE);
            scale = b.comment("First-person model scale.").defineInRange("firstPersonScale", 2.8, 1.4, 5.6);
            crosshairThreshold = b.comment("Hide the crosshair above this ADS weight. Set 1 to always show it.")
                    .defineInRange("hideCrosshairAbove", 0.08, 0, 1);
            b.pop(2);
        }
    }

    record Reload(int totalTicks, int feedTicks, Item supplyItem, SoundEvent sound) {}

    private static ForgeConfigSpec.ConfigValue<String> id(ForgeConfigSpec.Builder b, String name, String fallback) {
        return b.define(name, fallback, v -> v instanceof String text && ResourceLocation.tryParse(text) != null);
    }

    private static SoundEvent sound(ForgeConfigSpec.ConfigValue<String> setting, SoundEvent fallback) {
        SoundEvent selected = ForgeRegistries.SOUND_EVENTS.getValue(ResourceLocation.tryParse(setting.get()));
        return selected == null ? fallback : selected;
    }
}
