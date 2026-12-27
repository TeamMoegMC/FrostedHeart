package com.teammoeg.frostedheart.content.scenario.trigger;

import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.events.ObjectCompletedEvent;
import dev.ftb.mods.ftbquests.util.ProgressChange;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import net.minecraft.server.level.ServerPlayer;

/** Isolate optional FTB classes. Resolve live quest data again after a reload. */
public final class QuestConditions {
    /** Registered only on installations with FTB Quests. Offline members reconcile on their next login. */
    public static void register() {
        ObjectCompletedEvent.QUEST.register(event -> {
            for (var player : event.getOnlineMembers()) {
                var conductor = FHScenario.getNullable(player);
                if (conductor != null) conductor.objectives.questCompleted(event.getQuest().id);
            }
            return dev.architectury.event.EventResult.pass();
        });
    }

    public static long questId(String code) { return BaseQuestFile.parseCodeString(code); }

    /** Read actual completion, including quests completed before this objective was loaded. */
    public static boolean completed(ServerPlayer player, String code) {
        var file = ServerQuestFile.INSTANCE;
        if (file == null) return false;
        var quest = file.getQuest(questId(code));
        return quest != null && file.getOrCreateTeamData(player).isCompleted(quest);
    }

    /** Publish a normal scenario completion after the scenario result has already been committed. */
    public static void complete(ServerPlayer player, String code) {
        var file = ServerQuestFile.INSTANCE;
        if (file == null) return;
        var quest = file.getQuest(questId(code));
        if (quest == null) return;
        var team = file.getOrCreateTeamData(player);
        if (!team.isCompleted(quest)) {
            var change = new ProgressChange(file, quest, player.getUUID());
            change.setReset(false);
            quest.forceProgress(team, change);
        }
    }

    static PlayerTriggers.Condition create(String type, String code, int index) {
        long id = BaseQuestFile.parseCodeString(code);
        return sample -> {
            if ((sample.elapsed() - 1) % 10 != 0) return false;
            var file = ServerQuestFile.INSTANCE;
            if (file == null) return false;
            var quest = file.getQuest(id);
            if (quest == null) return false;
            var team = file.getOrCreateTeamData(sample.player());
            if (type.equals("quest_start")) return team.canStartTasks(quest);
            // FLEXIBLE allows collecting early, even while the story's prerequisites are incomplete.
            if (type.equals("quest_ready")) return team.areDependenciesComplete(quest);
            if (type.equals("quest_complete")) return quest.isCompletedRaw(team);
            var tasks = quest.getTasksAsList();
            if (index < 0 || index >= tasks.size()) return false;
            var task = tasks.get(index);
            return type.equals("task_team_complete") ? team.isCompleted(task) : task.isCompletedRaw(team);
        };
    }
}
