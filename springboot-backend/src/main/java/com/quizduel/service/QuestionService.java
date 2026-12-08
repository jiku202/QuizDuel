package com.quizduel.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.quizduel.dto.QuestionDtos.QuestionDto;
import com.quizduel.dto.QuestionDtos.QuestionRequest;
import com.quizduel.exception.ApiException;
import com.quizduel.security.CurrentUser;
import com.quizduel.util.Jdbc;
import com.quizduel.util.SectionScope;
import com.quizduel.util.Validation;

@Service
public class QuestionService {

    private static final List<String> LETTERS = List.of("A", "B", "C", "D");
    private static final List<String> DIFFICULTIES = List.of("Easy", "Medium", "Hard");

    private final JdbcTemplate jdbc;
    private final SectionScope scope;
    private final SectionService sections;
    private final TopicService topics;

    public QuestionService(JdbcTemplate jdbc, SectionScope scope, SectionService sections, TopicService topics) {
        this.jdbc = jdbc;
        this.scope = scope;
        this.sections = sections;
        this.topics = topics;
    }

    private static final RowMapper<QuestionDto> ROW = (rs, i) -> {
        Map<String, String> choices = new LinkedHashMap<>();
        choices.put("A", rs.getString("choice_a"));
        choices.put("B", rs.getString("choice_b"));
        choices.put("C", rs.getString("choice_c"));
        choices.put("D", rs.getString("choice_d"));
        long topicId = rs.getLong("topic_id");
        return new QuestionDto(rs.getLong("id"), rs.getLong("section_id"), rs.getString("topic"), rs.getString("text"),
                choices, rs.getString("correct_answer"), rs.getString("difficulty"), rs.wasNull() ? null : topicId);
    };

    /** Topics that are in any of these sections. */
    private static String topicsIn(List<Long> sectionIds) {
        return "SELECT ts.topic_id FROM topic_sections ts WHERE ts.section_id IN (" + SectionScope.placeholders(sectionIds) + ")";
    }

    /** By topicId, or by section(s) and optionally topic name (older clients). */
    public List<QuestionDto> list(CurrentUser teacher, String sectionId, String topic, Long topicId) {
        if (topicId != null) {
            topics.ownedIds(teacher, topicId);
            return jdbc.query("SELECT * FROM questions WHERE topic_id = ? ORDER BY id", ROW, topicId);
        }
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        List<Object> params = new ArrayList<>(ids);
        String sql = "SELECT * FROM questions WHERE topic_id IN (" + topicsIn(ids) + ")";
        if (topic != null && !topic.isBlank()) {
            sql += " AND topic = ?";
            params.add(topic);
        }
        return jdbc.query(sql + " ORDER BY id", ROW, params.toArray());
    }

    public List<String> topics(CurrentUser teacher, String sectionId) {
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        return jdbc.queryForList(
                "SELECT DISTINCT topic FROM questions WHERE topic_id IN (" + topicsIn(ids) + ") ORDER BY topic",
                String.class, ids.toArray());
    }

    @Transactional
    public QuestionDto create(CurrentUser teacher, QuestionRequest b) {
        validate(b, false);
        long topicId;
        if (b.topicId() != null) {
            topicId = topics.ownedIds(teacher, b.topicId())[0];
        } else {
            Validation.required("sectionId", b.sectionId(), "topic", b.topic());
            if (b.topic().isBlank()) throw ApiException.badRequest("topic cannot be empty");
            topicId = topics.ensure(sections.getOwned(teacher, b.sectionId()).id(), b.topic().trim());
        }
        long home = topics.ownedIds(teacher, topicId)[1];
        long id = Jdbc.insertReturningId(jdbc,
                "INSERT INTO questions (section_id, topic_id, topic, text, choice_a, choice_b, choice_c, choice_d, correct_answer, difficulty) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                home, topicId, topics.nameOf(topicId), b.text(), b.choices().get("A"), b.choices().get("B"), b.choices().get("C"),
                b.choices().get("D"), b.correctAnswer(), b.difficulty() != null ? b.difficulty() : "Easy");
        return jdbc.query("SELECT * FROM questions WHERE id = ?", ROW, id).get(0);
    }

    /** Any subset of the create fields. topicId (or a topic name) moves the question to another topic. */
    @Transactional
    public QuestionDto update(CurrentUser teacher, long id, QuestionRequest b) {
        QuestionDto q = owned(teacher, id);
        validate(b, true);
        Long topicId = q.topicId();
        if (b.topicId() != null) {
            topicId = topics.ownedIds(teacher, b.topicId())[0];
        } else if (b.topic() != null && !b.topic().trim().equalsIgnoreCase(q.topic())) {
            if (b.topic().isBlank()) throw ApiException.badRequest("topic cannot be empty");
            topicId = topics.ensure(q.sectionId(), b.topic().trim());   // a topic in the question's home section
        }
        if (topicId == null) topicId = topics.ensure(q.sectionId(), q.topic());
        long home = topics.ownedIds(teacher, topicId)[1];
        Map<String, String> c = b.choices();
        jdbc.update("UPDATE questions SET section_id = ?, topic_id = ?, topic = ?, text = ?, choice_a = ?, choice_b = ?, choice_c = ?, "
                        + "choice_d = ?, correct_answer = ?, difficulty = ? WHERE id = ?",
                home, topicId, topics.nameOf(topicId),
                b.text() != null ? b.text() : q.text(),
                c != null && c.get("A") != null ? c.get("A") : q.choices().get("A"),
                c != null && c.get("B") != null ? c.get("B") : q.choices().get("B"),
                c != null && c.get("C") != null ? c.get("C") : q.choices().get("C"),
                c != null && c.get("D") != null ? c.get("D") : q.choices().get("D"),
                b.correctAnswer() != null ? b.correctAnswer() : q.correctAnswer(),
                b.difficulty() != null ? b.difficulty() : q.difficulty(),
                id);
        return jdbc.query("SELECT * FROM questions WHERE id = ?", ROW, id).get(0);
    }

    @Transactional
    public void delete(CurrentUser teacher, long id) {
        owned(teacher, id);
        jdbc.update("DELETE FROM questions WHERE id = ?", id);
    }

    private QuestionDto owned(CurrentUser teacher, long id) {
        List<QuestionDto> rows = jdbc.query(
                "SELECT q.* FROM questions q JOIN sections s ON s.id = q.section_id WHERE q.id = ? AND s.teacher_id = ?",
                ROW, id, teacher.id());
        if (rows.isEmpty()) throw ApiException.notFound("Question not found");
        return rows.get(0);
    }

    private void validate(QuestionRequest b, boolean partial) {
        if (!partial) Validation.required("text", b.text(), "choices", b.choices(), "correctAnswer", b.correctAnswer());
        if (b.choices() != null) {
            for (String letter : LETTERS) {
                String v = b.choices().get(letter);
                if (v == null || v.isBlank()) {
                    throw ApiException.badRequest("choices must include non-empty A, B, C and D");
                }
            }
        }
        if (b.correctAnswer() != null && !LETTERS.contains(b.correctAnswer())) {
            throw ApiException.badRequest("correctAnswer must be A, B, C or D");
        }
        if (b.difficulty() != null && !DIFFICULTIES.contains(b.difficulty())) {
            throw ApiException.badRequest("difficulty must be one of " + String.join(", ", DIFFICULTIES));
        }
    }
}
