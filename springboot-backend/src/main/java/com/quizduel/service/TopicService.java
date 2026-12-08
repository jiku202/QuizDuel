package com.quizduel.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.quizduel.dto.TopicDtos.CopyTopicRequest;
import com.quizduel.dto.TopicDtos.SectionRef;
import com.quizduel.dto.TopicDtos.TopicDto;
import com.quizduel.dto.TopicDtos.TopicRequest;
import com.quizduel.exception.ApiException;
import com.quizduel.security.CurrentUser;
import com.quizduel.util.Jdbc;
import com.quizduel.util.SectionScope;
import com.quizduel.util.Validation;

/**
 * Topics hold questions and can be in several sections at once (topic_sections); the questions are shared by
 * all of them. topics.section_id and questions.section_id are the topic's "home" section, which is always one
 * of its sections (it moves when that section is taken off the topic or deleted).
 */
@Service
public class TopicService {

    private record TopicRow(long id, long homeId, String name) {}

    private final JdbcTemplate jdbc;
    private final SectionService sections;
    private final SectionScope scope;

    public TopicService(JdbcTemplate jdbc, SectionService sections, SectionScope scope) {
        this.jdbc = jdbc;
        this.sections = sections;
        this.scope = scope;
    }

    // ------------------------------------------------------------------ reading

    /** Topics in one section, or in any of the teacher's sections when sectionId is empty. */
    @Transactional
    public List<TopicDto> list(CurrentUser teacher, String sectionId) {
        backfill();
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        List<TopicRow> rows = jdbc.query(
                "SELECT DISTINCT t.id, t.section_id, t.name FROM topics t JOIN topic_sections ts ON ts.topic_id = t.id "
                        + "WHERE ts.section_id IN (" + SectionScope.placeholders(ids) + ") ORDER BY t.name, t.id",
                (rs, i) -> new TopicRow(rs.getLong("id"), rs.getLong("section_id"), rs.getString("name")), ids.toArray());
        Long only = sectionId != null && !sectionId.isBlank() ? ids.get(0) : null;
        List<TopicDto> out = new ArrayList<>();
        for (TopicRow t : rows) out.add(toDto(t, only));
        return out;
    }

    private TopicDto toDto(TopicRow t, Long listedSection) {
        List<SectionRef> refs = jdbc.query(
                "SELECT s.id, s.name FROM topic_sections ts JOIN sections s ON s.id = ts.section_id WHERE ts.topic_id = ? ORDER BY s.name",
                (rs, i) -> new SectionRef(rs.getLong("id"), rs.getString("name")), t.id());
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM questions WHERE topic_id = ?", Integer.class, t.id());
        long sid;
        String sname;
        if (listedSection != null) {
            sid = listedSection;
            sname = refs.stream().filter(r -> r.id() == listedSection).map(SectionRef::name).findFirst().orElse("");
        } else {
            sid = refs.isEmpty() ? t.homeId() : refs.get(0).id();
            sname = refs.stream().map(SectionRef::name).collect(Collectors.joining(", "));
        }
        return new TopicDto(t.id(), sid, sname, t.name(), count == null ? 0 : count, refs);
    }

    private TopicDto dto(long id) {
        return toDto(row(id), null);
    }

    private TopicRow row(long id) {
        List<TopicRow> rows = jdbc.query("SELECT id, section_id, name FROM topics WHERE id = ?",
                (rs, i) -> new TopicRow(rs.getLong("id"), rs.getLong("section_id"), rs.getString("name")), id);
        if (rows.isEmpty()) throw ApiException.notFound("Topic not found");
        return rows.get(0);
    }

    // ------------------------------------------------------------------ create / edit / delete

    /** POST {name, sectionIds} (or {name, sectionId}). */
    @Transactional
    public TopicDto create(CurrentUser teacher, TopicRequest b) {
        Validation.required("name", b.name());
        List<Long> secs = ownedSections(teacher, b.sectionIds() != null ? b.sectionIds()
                : b.sectionId() != null ? List.of(b.sectionId()) : List.of());
        String name = cleanName(b.name());
        checkNameFree(secs, name, 0);
        long id = Jdbc.insertReturningId(jdbc, "INSERT INTO topics (section_id, name) VALUES (?, ?)", secs.get(0), name);
        for (Long s : secs) jdbc.update("INSERT INTO topic_sections (topic_id, section_id) VALUES (?, ?)", id, s);
        return dto(id);
    }

    /**
     * Edit a topic: rename it and/or change which sections it is in. Taking a section off a topic means that
     * section's battles no longer use its questions; the questions themselves stay with the topic.
     */
    @Transactional
    public TopicDto update(CurrentUser teacher, long id, TopicRequest b) {
        TopicRow t = owned(teacher, id);
        String name = b.name() != null ? cleanName(b.name()) : t.name();
        if (name.isEmpty()) throw ApiException.badRequest("Topic name cannot be empty");
        List<Long> secs = b.sectionIds() != null ? ownedSections(teacher, b.sectionIds()) : linkedSections(t.id());
        checkNameFree(secs, name, t.id());

        long home = secs.contains(t.homeId()) ? t.homeId() : secs.get(0);
        jdbc.update("UPDATE topics SET name = ?, section_id = ? WHERE id = ?", name, home, t.id());
        jdbc.update("UPDATE questions SET topic = ?, section_id = ? WHERE topic_id = ?", name, home, t.id());
        if (b.sectionIds() != null) {
            List<Long> before = linkedSections(t.id());
            for (Long s : before) if (!secs.contains(s)) jdbc.update("DELETE FROM topic_sections WHERE topic_id = ? AND section_id = ?", t.id(), s);
            for (Long s : secs) if (!before.contains(s)) jdbc.update("INSERT INTO topic_sections (topic_id, section_id) VALUES (?, ?)", t.id(), s);
        }
        return dto(t.id());
    }

    /** Kept for older clients: adds the topic to another section (its questions are shared, not copied). */
    @Transactional
    public TopicDto copyTo(CurrentUser teacher, long id, CopyTopicRequest b) {
        TopicRow t = owned(teacher, id);
        Validation.required("sectionId", b.sectionId());
        long target = sections.getOwned(teacher, b.sectionId()).id();
        List<Long> secs = linkedSections(t.id());
        if (secs.contains(target)) throw ApiException.badRequest("The topic is already in that section");
        checkNameFree(List.of(target), t.name(), t.id());
        jdbc.update("INSERT INTO topic_sections (topic_id, section_id) VALUES (?, ?)", t.id(), target);
        return dto(t.id());
    }

    /** Deletes the topic and all of its questions, from every section it is in. */
    @Transactional
    public void delete(CurrentUser teacher, long id) {
        TopicRow t = owned(teacher, id);
        jdbc.update("DELETE FROM questions WHERE topic_id = ?", t.id());
        jdbc.update("DELETE FROM topics WHERE id = ?", t.id());
    }

    // ------------------------------------------------------------------ used by questions

    /** The topic with this name in this section, created (only in that section) if there isn't one yet. */
    @Transactional
    public long ensure(long sectionId, String name) {
        Long found = findInSection(sectionId, name);
        if (found != null) return found;
        long id = Jdbc.insertReturningId(jdbc, "INSERT INTO topics (section_id, name) VALUES (?, ?)", sectionId, name);
        jdbc.update("INSERT INTO topic_sections (topic_id, section_id) VALUES (?, ?)", id, sectionId);
        return id;
    }

    public Long findInSection(long sectionId, String name) {
        List<Long> ids = jdbc.queryForList(
                "SELECT t.id FROM topics t JOIN topic_sections ts ON ts.topic_id = t.id WHERE ts.section_id = ? AND LOWER(t.name) = LOWER(?)",
                Long.class, sectionId, name.trim());
        return ids.isEmpty() ? null : ids.get(0);
    }

    /** Checks the teacher owns the topic; returns {id, homeSectionId}. */
    public long[] ownedIds(CurrentUser teacher, long id) {
        TopicRow t = owned(teacher, id);
        return new long[] {t.id(), t.homeId()};
    }

    public String nameOf(long id) {
        return row(id).name();
    }

    public List<Long> linkedSections(long topicId) {
        return jdbc.queryForList("SELECT section_id FROM topic_sections WHERE topic_id = ? ORDER BY section_id", Long.class, topicId);
    }

    /**
     * Brings older data up to date: every question gets a topic, and every topic is in at least its home
     * section. Safe to run any time (it only touches rows that are missing something).
     */
    @Transactional
    public void backfill() {
        jdbc.update("INSERT INTO topics (section_id, name) SELECT DISTINCT q.section_id, q.topic FROM questions q "
                + "WHERE q.topic_id IS NULL AND NOT EXISTS (SELECT 1 FROM topics t WHERE t.section_id = q.section_id AND t.name = q.topic)");
        jdbc.update("INSERT INTO topic_sections (topic_id, section_id) SELECT t.id, t.section_id FROM topics t "
                + "WHERE NOT EXISTS (SELECT 1 FROM topic_sections ts WHERE ts.topic_id = t.id)");
        jdbc.update("UPDATE questions q SET topic_id = (SELECT t.id FROM topics t WHERE t.section_id = q.section_id AND t.name = q.topic) "
                + "WHERE q.topic_id IS NULL");
    }

    // ------------------------------------------------------------------ helpers

    private TopicRow owned(CurrentUser teacher, long id) {
        List<TopicRow> rows = jdbc.query(
                "SELECT t.id, t.section_id, t.name FROM topics t JOIN sections s ON s.id = t.section_id WHERE t.id = ? AND s.teacher_id = ?",
                (rs, i) -> new TopicRow(rs.getLong("id"), rs.getLong("section_id"), rs.getString("name")), id, teacher.id());
        if (rows.isEmpty()) throw ApiException.notFound("Topic not found");
        return rows.get(0);
    }

    private List<Long> ownedSections(CurrentUser teacher, List<Long> ids) {
        List<Long> out = new ArrayList<>(new LinkedHashSet<>(ids == null ? List.<Long>of() : ids));
        out.removeIf(java.util.Objects::isNull);
        if (out.isEmpty()) throw ApiException.badRequest("Pick at least one section for the topic");
        for (Long s : out) sections.getOwned(teacher, s);
        return out;
    }

    /** A section can't have two topics with the same name. */
    private void checkNameFree(List<Long> secs, String name, long exceptId) {
        List<String> clashes = jdbc.queryForList(
                "SELECT DISTINCT s.name FROM topics t JOIN topic_sections ts ON ts.topic_id = t.id JOIN sections s ON s.id = ts.section_id "
                        + "WHERE ts.section_id IN (" + SectionScope.placeholders(secs) + ") AND LOWER(t.name) = LOWER(?) AND t.id <> ?",
                String.class, concat(secs, name, exceptId));
        if (!clashes.isEmpty()) {
            throw ApiException.conflict(String.join(", ", clashes) + " already has a topic named \"" + name + "\"");
        }
    }

    private static Object[] concat(List<Long> ids, Object... more) {
        List<Object> all = new ArrayList<>(ids);
        for (Object m : more) all.add(m);
        return all.toArray();
    }

    private static String cleanName(String raw) {
        String name = raw.trim();
        if (name.isEmpty()) throw ApiException.badRequest("Topic name cannot be empty");
        if (name.length() > 120) throw ApiException.badRequest("Topic name must be 120 characters or fewer");
        return name;
    }
}
