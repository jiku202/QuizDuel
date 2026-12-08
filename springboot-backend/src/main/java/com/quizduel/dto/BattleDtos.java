package com.quizduel.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public final class BattleDtos {
    private BattleDtos() {}

    /**
     * Chosen by the teacher when generating; all optional, defaulting to the section's saved settings, and whatever
     * is chosen is saved on the section. battleTime = "HH:mm". topic = the topic to use ("" = random).
     * battleDays = the days the battles then repeat on automatically, e.g. ["MON","WED","FRI"] ([] = no repeat).
     * weekendBattles is only kept for older clients.
     */
    public record GenerateRequest(Long sectionId, String battleTime, Boolean weekendBattles, String topic, List<String> battleDays,
                                  String name) {}

    /**
     * setId / name = the named battle that was created. round = which one of the day it is (generating again the
     * same day adds another). alreadyExisted is always false now.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GenerateResult(int created, boolean alreadyExisted, String date, String topic, int round, long setId, String name) {}

    /**
     * Edit a named battle: any of name, battleTime, topic ("" = a new random topic), repeatDays. repeatDays sets
     * the days its repeating battle runs on (it becomes repeating if it wasn't); [] stops the repeat (finalizes it).
     * Name, time and topic also apply to the battles it creates from now on.
     */
    public record UpdateSetRequest(String name, String battleTime, String topic, List<String> repeatDays) {}

    /**
     * A repeating battle: a new named battle is created from it on repeatDays. status = active | paused | finalized.
     * nextDate = when the next one is created (null when paused or finalized). topic null = random each time.
     */
    public record SeriesDto(long id, long sectionId, String sectionName, String name, String battleTime, String topic,
                            List<String> repeatDays, String status, String nextDate, String lastRunDate) {}

    /**
     * One named battle (everything one "Generate" created) and its matches. started = a student has already
     * answered, so the topic can no longer change. series = its repeating battle, or null for a one-time battle.
     */
    public record BattleSetDto(long id, long sectionId, String sectionName, String name, String date, String battleTime,
                               String topic, boolean randomTopic, int round, boolean auto, int matches, int completed,
                               boolean started, List<BattleRow> battles, SeriesDto series) {}

    public record AnswerItem(Long questionId, String selected, Double timeTaken) {}

    public record SubmitAnswersRequest(List<AnswerItem> answers) {}

    /**
     * One row of the battle tables. winner/result/topic may be null. seriesStatus = active | paused | finalized
     * when the match belongs to a repeating battle (null for a one-time battle); a paused match can't be played.
     */
    public record BattleRow(long id, long sectionId, String date, String topic, String status, String statusLabel,
                            String result, int player1Score, int player2Score, String player1, String player2,
                            String winner, String battleTime, int round, Long setId, String setName,
                            Long seriesId, String seriesStatus, List<String> repeatDays) {}

    public record SubmitResponse(int score, int total, BattleRow battle) {}
}
