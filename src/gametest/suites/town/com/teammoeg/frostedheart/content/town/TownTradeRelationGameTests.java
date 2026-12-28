/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.town;

import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.AbstractTeam;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.chorda.dataholders.team.TeamsAPIProvider;
import com.teammoeg.frostedheart.content.trade.FHVillagerData;
import com.teammoeg.frostedheart.content.trade.RelationModifier;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Residents do not count players of their own town as foreigners. */
@GameTestHolder("frostedheart_town_trade")
@PrefixGameTestTemplate(false)
public final class TownTradeRelationGameTests {
    @GameTest(template = "empty")
    public static void onlyOutsidersAreForeignToResidents(GameTestHelper helper) {
        var fixture = TeamTownPersistenceGameTests.populatedTown(helper, "trade-relation");
        AbstractTeam own = fixture.holder().getTeam();
        AbstractTeam other = new TeamTownPersistenceGameTests.TestTeam(UUID.randomUUID(), "trade-outsider");
        ServerPlayer member = player(helper, "trade-member");
        ServerPlayer outsider = player(helper, "trade-outsider");
        TeamsAPIProvider previous = TeamsAPI.getAPI();
        try {
            TeamsAPI.register(new TeamsAPIProvider() {
                public AbstractTeam getTeamByPlayer(ServerPlayer player) {
                    return player == member ? own : player == outsider ? other : previous.getTeamByPlayer(player);
                }
                public AbstractTeam getTeamByUuid(UUID id) {
                    return own.getId().equals(id) ? own : other.getId().equals(id) ? other : previous.getTeamByUuid(id);
                }
                public String getProviderName() { return "town-trade-test"; }
            });
            FHVillagerData resident = fixture.sim().getTradeData(fixture.resident().getSimId());
            helper.assertTrue(foreigner(resident, member) == 0, "a resident treats a player of the same town as a foreigner");
            helper.assertTrue(foreigner(resident, outsider) == -10, "a player of another team is still a foreigner");
            helper.assertTrue(foreigner(new FHVillagerData(null), member) == -10, "a citizen without a town still sees a foreigner");
        } finally {
            TeamsAPI.register(previous);
            var outsiderData = CTeamDataManager.INSTANCE.findByExternalTeamId(other.getId());
            if (outsiderData != null) CTeamDataManager.INSTANCE.retire(outsiderData, false);
        }
        helper.succeed();
    }

    private static int foreigner(FHVillagerData citizen, ServerPlayer player) {
        return citizen.getRelationShip(player).get(RelationModifier.FOREIGNER);
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        return new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
    }
}
