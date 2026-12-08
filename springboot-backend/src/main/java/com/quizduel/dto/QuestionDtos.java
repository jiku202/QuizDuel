package com.quizduel.dto;

import java.util.Map;

public final class QuestionDtos {
    private QuestionDtos() {}

    /**
     * choices is a map with keys "A".."D". Used for both create and (partial) update.
     * The topic is given by topicId, or by sectionId + topic name (older clients). On update, topicId / topic
     * moves the question to another topic.
     */
    public record QuestionRequest(Long sectionId, String topic, String text, Map<String, String> choices,
                                  String correctAnswer, String difficulty, Long topicId) {}

    /** sectionId = the topic's first ("home") section; the question is shared by all of the topic's sections. */
    public record QuestionDto(long id, long sectionId, String topic, String text, Map<String, String> choices,
                              String correctAnswer, String difficulty, Long topicId) {}
}
