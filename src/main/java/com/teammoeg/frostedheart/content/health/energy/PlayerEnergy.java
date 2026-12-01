package com.teammoeg.frostedheart.content.health.energy;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.io.NBTSerializable;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHMobEffects;
import com.teammoeg.frostedheart.content.climate.player.PlayerTemperatureData;
import com.teammoeg.frostedheart.content.health.capability.NutritionCapability;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Personal research energy. Fractional points accrue on the server; all displays and purchases use whole points. */
public final class PlayerEnergy implements NBTSerializable {
    public static final int NEUTRAL = 25_000;
    public static final int REWARD_LIMIT = 90_000;
    private double balance = NEUTRAL;
    private double sleepQuality;
    private long lastSleepDay = Long.MIN_VALUE;
    private long awakeSeconds;
    private int saunaSeconds;

    /** Whole points available to this player. New player data starts at neutral energy. */
    public static int available(Player player) {
        return FHCapabilities.PLAYER_ENERGY.getCapability(player).map(PlayerEnergy::points).orElse(NEUTRAL);
    }

    public int points() {
        return (int) balance;
    }

    private static double teamDivisor(ServerPlayer player) {
        var team = CTeamDataManager.get(player);
        int members = team == null ? 1 : team.getOnlineMembers().size();
        return 1 + 0.8 * Math.max(0, members - 1);
    }

    /** Advance one online second. Abnormal temperature pauses the balance, while sleep continues to age. */
    public void tickSecond(ServerPlayer player) {
        awakeSeconds++;
        if (player.hasEffect(FHMobEffects.HYPOTHERMIA.get()) || player.hasEffect(FHMobEffects.HYPERTHERMIA.get())) return;
        var diet = NutritionCapability.getCapability(player).orElse(null);
        if (diet == null) return;
        var food = diet.get();
        double nutrition = (food.fat() + food.protein() + food.carbohydrate() + food.vegetable()) / 400.0;
        double days = awakeSeconds / 1200.0;
        double sleep = sleepQuality == 0 ? 0 : sleepQuality / (Math.pow(days, 6) + 2 * sleepQuality);
        double scale = 30_000 * (0.5 + sleep);
        double internal = balance + 10_000;
        double delta = (0.3934 * (1 - internal / scale) + 1.3493 * (nutrition - 0.4)) * internal / 1200;
        update(player, Math.max(0, balance + delta / teamDivisor(player)));
    }

    /** The aftereffect lasts 1,150 online seconds. It does not prolong the sauna room's heat. */
    public void startSauna(ServerPlayer player) {
        if (saunaSeconds == 0) {
            saunaSeconds = 1_150;
            reward(player, 1_000);
        }
    }

    public void tickSaunaSecond(ServerPlayer player) {
        if (saunaSeconds > 0 && --saunaSeconds % 5 == 0) reward(player, 9);
    }

    /** Record one qualifying sleep per shifted world day, using the sleeper's local environment and clothing. */
    public void recordSleep(ServerPlayer player) {
        long day = Math.floorDiv(player.level().getDayTime() + 12_000, 24_000);
        if (day == lastSleepDay) return;
        PlayerTemperatureData.getCapability(player).ifPresent(body -> {
            double temperature = body.getDisplayTemperatureC() + 30 / (0.5 + body.clothingExchangeFactor(player));
            sleepQuality = Math.pow(10, 4 - Math.abs(temperature - 40) / 10);
            lastSleepDay = day;
            awakeSeconds = 0;
        });
    }

    /** Add a direct reward, retaining any pre-existing balance above the reward ceiling. */
    public static void reward(ServerPlayer player, int amount) {
        FHCapabilities.PLAYER_ENERGY.getCapability(player).ifPresent(energy -> {
            double room = Math.max(0, REWARD_LIMIT - energy.balance);
            energy.update(player, energy.balance + Math.min(room, amount / teamDivisor(player)));
        });
    }

    /** Called once for a successful DailyKitchen wish, using the food diversity recorded for that menu. */
    public static void rewardWantedFood(ServerPlayer player, int foodKinds) {
        reward(player, (int) ((5_000 + available(player)) * Math.min(foodKinds / 200.0, 0.5)));
    }

    /** Deduct a verified price on the server thread after the stage accepts the win. */
    public void spend(ServerPlayer player, int cost) {
        update(player, balance - cost);
    }

    private void update(ServerPlayer player, double next) {
        int previous = points();
        balance = next;
        if (previous != points()) sync(player);
    }

    public void sync(ServerPlayer player) {
        FHNetwork.INSTANCE.sendPlayer(player, new PlayerEnergySyncPacket(points()));
    }

    void receive(int points) {
        balance = points;
    }

    /** Preserve a dimension clone; on death halve whole points and discard the last sleep. */
    public void copyFrom(PlayerEnergy old, boolean death) {
        if (death) {
            balance = old.points() / 2;
        } else {
            balance = old.balance;
            sleepQuality = old.sleepQuality;
            lastSleepDay = old.lastSleepDay;
            awakeSeconds = old.awakeSeconds;
            saunaSeconds = old.saunaSeconds;
        }
    }

    @Override public void save(CompoundTag tag, boolean packet) {
        tag.putDouble("energy", balance);
        tag.putDouble("sleepQuality", sleepQuality);
        tag.putLong("lastSleepDay", lastSleepDay);
        tag.putLong("awakeSeconds", awakeSeconds);
        tag.putInt("saunaSeconds", saunaSeconds);
    }

    @Override public void load(CompoundTag tag, boolean packet) {
        balance = tag.contains("energy") ? Math.max(0, tag.getDouble("energy")) : NEUTRAL;
        sleepQuality = tag.getDouble("sleepQuality");
        lastSleepDay = tag.contains("lastSleepDay") ? tag.getLong("lastSleepDay") : Long.MIN_VALUE;
        awakeSeconds = tag.getLong("awakeSeconds");
        saunaSeconds = tag.getInt("saunaSeconds");
    }
}
