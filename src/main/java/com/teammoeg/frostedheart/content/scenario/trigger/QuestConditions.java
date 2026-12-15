package com.teammoeg.frostedheart.content.scenario.trigger;

import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;

/** Isolate optional FTB classes. Resolve live quest data again after a reload. */
final class QuestConditions {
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
            if (type.equals("quest_complete")) return quest.isCompletedRaw(team);
            var tasks = quest.getTasksAsList();
            if (index < 0 || index >= tasks.size()) return false;
            var task = tasks.get(index);
            return type.equals("task_team_complete") ? team.isCompleted(task) : task.isCompletedRaw(team);
        };
    }
}
