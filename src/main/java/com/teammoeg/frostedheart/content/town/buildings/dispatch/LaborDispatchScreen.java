package com.teammoeg.frostedheart.content.town.buildings.dispatch;

import java.util.ArrayList;
import java.util.List;

import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.chorda.client.icon.CIcons;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseScreen;
import com.teammoeg.frostedheart.content.town.client.TownClientUpdates;
import com.teammoeg.frostedheart.content.town.client.board.BoardWidgets;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardBuildingScreen;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardIcons;
import com.teammoeg.frostedheart.content.town.tabs.TownInfoPanel;
import com.teammoeg.frostedheart.content.town.ui.view.BoardPresenters;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

public class LaborDispatchScreen extends NoticeBoardBuildingScreen<LaborDispatchMenu> {
    public LaborDispatchScreen(LaborDispatchMenu menu) {
        super(menu);
    }

    private static Component t(String key, Object... args) {
        return Component.translatable("gui.frostedheart.labor_dispatch." + key, args);
    }

    @Override
    protected void addTabs(List<Tab> tabs, boolean detailed) {
        tabs.add(new Tab(CIcons.getIcon(FHBlocks.LABOR_DISPATCH.get()), t("overview"), false, this::overview));
        tabs.add(new Tab(CIcons.getIcon(Items.WRITABLE_BOOK), t("staff"), false, this::staff));
    }

    private Header header(UILayer layer, boolean tall) {
        var building = menu.getBuilding().orElse(null);
        var town = menu.getTown().orElse(null);
        String name = town == null ? "" : town.getName();
        Header header;
        if (building == null || town == null) {
            header = new Header(Component.translatable("container.frostedheart.labor_dispatch"), Component.empty(),
                    Status.STOPPED, List.of(BoardPresenters.b("reason.missing")), 0);
        } else {
            List<TownInfoPanel.Row> failures = new ArrayList<>();
            MineBaseScreen.appendCommonFailures(failures, building);
            if (building.getArea() < 9) failures.add(MineBaseScreen.failure("gui.frostedheart.town.failure.area", building.getArea(), 9));
            if (building.getVolume() < 18) failures.add(MineBaseScreen.failure("gui.frostedheart.town.failure.volume", building.getVolume(), 18));
            List<Component> stopped = new ArrayList<>();
            failures.forEach(row -> stopped.add(row.text()));
            if (building.getWardrobes() == 0) stopped.add(t("missing"));
            int workers = building.availableWorkers(town);
            if (stopped.isEmpty() && workers < 2 && building.getLaborSupply() == 0) stopped.add(t("pair"));
            long day = TownClientUpdates.currentTown().map(TeamTownData::getTownDay).orElse(0L);
            header = BoardPresenters.header(building, town, pos(), name, day, stopped,
                    workers < building.getMaxResidents() ? List.of(t("short")) : List.of(), 0);
        }
        trackStatus(header.status());
        BoardWidgets.header(layer, contentWidth(), tall, header, CIcons.getIcon(FHBlocks.LABOR_DISPATCH.get()), name, this::stampScale);
        return header;
    }

    private void overview(UILayer layer) {
        Header header = header(layer, true);
        var building = menu.getBuilding().orElse(null);
        var town = menu.getTown().orElse(null);
        if (building == null || town == null) return;
        int w = contentWidth();
        int[] widths = BoardWidgets.widths(w, 6, 1, 1, 1);
        int slots = building.getMaxResidents();
        BoardWidgets.stat(layer, new Stat(t("wardrobes"), Component.literal(String.valueOf(building.getWardrobes())),
                t("slots", slots), Tone.NORMAL, List.of(t("capacity"))),
                0, 38, widths[0], 52, NoticeBoardIcons.PIN_RED, 0.5f, 0, this::openTab);
        BoardWidgets.stat(layer, new Stat(t("staff"), Component.literal(building.availableWorkers(town) + " / " + slots),
                t("roster"), Tone.NORMAL, List.of(t("pair")), 1),
                widths[0] + 6, 38, widths[1], 52, NoticeBoardIcons.PIN_BLUE, -0.4f, 0, this::openTab);
        BoardWidgets.stat(layer, new Stat(t("labor"), Component.literal(String.valueOf(building.getLaborSupply())),
                t("morning"), Tone.NORMAL, List.of(t("rule"))),
                w - widths[2], 38, widths[2], 52, NoticeBoardIcons.PIN_GREEN, 0.4f, 0, this::openTab);
        List<Component> tips = new ArrayList<>(header.reasons());
        tips.add(t("capacity"));
        tips.add(t("rule"));
        BoardWidgets.tips(layer, t("guide"), tips, 0, 98, w, contentHeight() - 98);
    }

    private void staff(UILayer layer) {
        header(layer, false);
        var building = menu.getBuilding().orElse(null);
        var town = menu.getTown().orElse(null);
        if (building == null || town == null) return;
        var people = menu.getResidents().stream().map(resident -> {
            boolean working = building.isBuildingWorkable() && building.canResidentWork(resident);
            return BoardPresenters.person(resident, working, working ? 1 : 0, LaborDispatchBuilding.class,
                    null, null, 0, 0, List.of(), town.getTownBuildings());
        }).toList();
        int slots = building.getMaxResidents();
        BoardWidgets.workers(layer, 0, 30, contentWidth(), contentHeight() - 30, t("workers", building.availableWorkers(town)),
                people, t("slots", slots), Math.max(0, slots - people.size()), selectedPerson, id -> {
                    selectedPerson = id;
                    refreshElements();
                }, t("empty"), List.of(t("rule")));
    }
}
