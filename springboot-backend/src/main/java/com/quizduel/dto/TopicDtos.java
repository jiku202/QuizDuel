package com.quizduel.dto;

import java.util.List;

public final class TopicDtos {
    private TopicDtos() {}

    /**
     * Create: name + sectionIds (or a single sectionId, as older clients send).
     * Edit: any of name / sectionIds; sectionIds replaces the topic's sections (at least one).
     */
    public record TopicRequest(Long sectionId, String name, List<Long> sectionIds) {}

    public record SectionRef(long id, String name) {}

    /**
     * A topic and every section it is in (its questions are shared by all of them). sectionId / sectionName are
     * kept for older clients: the section being listed, or (when listing all) the topic's first section and
     * every section's name joined.
     */
    public record TopicDto(long id, long sectionId, String sectionName, String name, int questionCount, List<SectionRef> sections) {}

    /** Adds a topic to another section (its questions are shared; copyQuestions is ignored now). */
    public record CopyTopicRequest(Long sectionId, Boolean copyQuestions) {}
}
