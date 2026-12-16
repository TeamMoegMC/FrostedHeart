package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponSnapshot;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponItem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Named one-shot client effects. The model maps a step slot and zero-based commit index to an effect. */
public final class WeaponCueEffects {
    private static final Map<ResourceLocation, Consumer<LivingEntity>> TYPES = new HashMap<>();
    static { register(new ResourceLocation(FHMain.MODID, "spark"), actor -> actor.level().addParticle(
            ParticleTypes.ELECTRIC_SPARK, actor.getX(), actor.getEyeY() - .25, actor.getZ(), 0, .015, 0)); }
    private final Map<String, Map<String, Consumer<LivingEntity>>> slots = new HashMap<>();

    /** Register a client-side presentation callback during setup. It will only see a new authoritative commit. */
    public static synchronized void register(ResourceLocation id, Consumer<LivingEntity> effect) { TYPES.put(id, effect); }

    WeaponCueEffects(JsonObject bindings) {
        if (bindings == null) return;
        bindings.entrySet().forEach(slot -> {
            if (!slot.getValue().isJsonObject()) {
                FHMain.LOGGER.warn("Skipping {} effects: expected a marker-to-effect map", slot.getKey());
                return;
            }
            var effects = new HashMap<String, Consumer<LivingEntity>>();
            slot.getValue().getAsJsonObject().entrySet().forEach(event -> {
                try {
                    var effect = TYPES.get(new ResourceLocation(event.getValue().getAsString()));
                    if (effect != null) effects.put(event.getKey(), effect);
                    else FHMain.LOGGER.warn("Unknown effect {} on {}", event.getValue(), slot.getKey());
                } catch (RuntimeException invalid) {
                    FHMain.LOGGER.warn("Skipping effect {} on {}: {}", event.getKey(), slot.getKey(), invalid.toString());
                }
            });
            slots.put(slot.getKey(), effects);
        });
    }

    /** Play accepted shots, including misses, and show contact particles only on impact. */
    static void impact(ClientLevel level, @Nullable Entity actor, WeaponSnapshot shot) {
        if (shot.kind() == WeaponSnapshot.SHOT && actor instanceof LivingEntity holder
                && shot.stackId() != null && WeaponItem.hasIdentity(holder.getMainHandItem(), shot.stackId())) {
            var model = WeaponModels.get(holder.getMainHandItem().getItem());
            if (model != null) model.sounds.play("shot", holder);
        }
        boolean block = shot.hitBlock();
        if (!block && !shot.hitEntity()) return;
        var point = shot.end();
        if (point == null || actor == null) return;
        var direction = point.subtract(actor.getEyePosition()).normalize();
        var position = BlockPos.containing(point.add(direction.scale(.01)));
        if (!level.hasChunkAt(position)) return;
        var state = block ? level.getBlockState(position) : null;
        if (block && state.isAir()) return;
        var particle = block ? new BlockParticleOption(ParticleTypes.BLOCK, state) : ParticleTypes.CRIT;
        var origin = point.subtract(direction.scale(.035));
        for (int i = 0; i < 4; i++) {
            var random = level.random;
            level.addParticle(particle, origin.x, origin.y, origin.z,
                    -.08 * direction.x + (random.nextFloat() - .5) * .12,
                    -.08 * direction.y + random.nextFloat() * .10,
                    -.08 * direction.z + (random.nextFloat() - .5) * .12);
        }
    }

    void crossed(LivingEntity actor, WeaponSnapshot.ReloadView step, int before) {
        var effects = slots.get(step.slot());
        if (effects == null) return;
        for (int i = before; i < Math.min(step.markers(), step.markerNames().size()); i++) {
            var effect = effects.get(step.markerNames().get(i));
            if (effect != null) effect.accept(actor);
        }
    }
}
