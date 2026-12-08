package com.quizduel.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.quizduel.config.GameRules;
import com.quizduel.dto.BattleDtos.AnswerItem;
import com.quizduel.dto.BattleDtos.BattleRow;
import com.quizduel.dto.BattleDtos.BattleSetDto;
import com.quizduel.dto.BattleDtos.GenerateResult;
import com.quizduel.dto.BattleDtos.SeriesDto;
import com.quizduel.dto.BattleDtos.SubmitResponse;
import com.quizduel.dto.BattleDtos.UpdateSetRequest;
import com.quizduel.dto.SectionDtos.SectionRow;
import com.quizduel.exception.ApiException;
import com.quizduel.security.CurrentUser;
import com.quizduel.util.AppClock;
import com.quizduel.util.BattleDays;
import com.quizduel.util.Jdbc;
import com.quizduel.util.SectionScope;
import com.quizduel.util.Validation;

/** Daily matchmaking, answer scoring, winners, points, streaks and badges. */
@Service
public class BattleService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BattleService.class);

    private static final java.util.regex.Pattern TIME = java.util.regex.Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");

    private static final Map<String, String> STATUS_LABEL =
            Map.of("pending", "Pending", "in_progress", "In Progress", "completed", "Completed");

    /** Shared SELECT behind every battle table. player2 NULL means the Practice Bot. */
    private static final String BATTLE_LIST_SQL =
            "SELECT b.id, b.section_id, b.battle_date, b.battle_time, b.round_no, b.topic, b.status, b.result, b.player1_score, b.player2_score, "
                    + "b.set_id, bs.name AS set_name, bs.series_id, ser.status AS series_status, ser.repeat_days, "
                    + "u1.name AS p1_name, COALESCE(u2.name, 'Practice Bot') AS p2_name "
                    + "FROM battles b JOIN users u1 ON u1.id = b.player1_id LEFT JOIN users u2 ON u2.id = b.player2_id "
                    + "LEFT JOIN battle_sets bs ON bs.id = b.set_id LEFT JOIN battle_series ser ON ser.id = bs.series_id";

    private final JdbcTemplate jdbc;
    private final SectionService sections;
    private final SectionScope scope;
    private final AppClock clock;
    private final Random random = new Random();

    public BattleService(JdbcTemplate jdbc, SectionService sections, SectionScope scope, AppClock clock) {
        this.jdbc = jdbc;
        this.sections = sections;
        this.scope = scope;
        this.clock = clock;
    }

    private static BattleRow mapRow(ResultSet rs, int i) throws SQLException {
        String status = rs.getString("status");
        String result = rs.getString("result");
        String p1 = rs.getString("p1_name");
        String p2 = rs.getString("p2_name");
        String winner = "p1".equals(result) ? p1 : "p2".equals(result) ? p2 : "draw".equals(result) ? "Draw" : null;
        long set = rs.getLong("set_id");
        Long setId = rs.wasNull() ? null : set;
        long ser = rs.getLong("series_id");
        Long seriesId = rs.wasNull() ? null : ser;
        return new BattleRow(rs.getLong("id"), rs.getLong("section_id"), rs.getString("battle_date"),
                rs.getString("topic"), status, STATUS_LABEL.get(status), result,
                rs.getInt("player1_score"), rs.getInt("player2_score"), p1, p2, winner, rs.getString("battle_time"),
                rs.getInt("round_no"), setId, rs.getString("set_name"),
                seriesId, rs.getString("series_status"), seriesId == null ? null : BattleDays.toList(rs.getString("repeat_days")));
    }

    // ------------------------------------------------------------------ teacher queries

    public List<BattleRow> today(CurrentUser teacher, String sectionId) {
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        List<Object> params = new ArrayList<>();
        params.add(clock.today());
        params.addAll(ids);
        return jdbc.query(BATTLE_LIST_SQL + " WHERE b.battle_date = ? AND b.section_id IN (" + SectionScope.placeholders(ids)
                + ") ORDER BY b.round_no DESC, b.id", BattleService::mapRow, params.toArray());
    }

    /** Completed battles, newest first (later rounds of a day above earlier ones). */
    public List<BattleRow> log(CurrentUser teacher, String sectionId, Integer limit) {
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        int cap = Math.min(limit != null && limit > 0 ? limit : 50, 200);
        List<Object> params = new ArrayList<>(ids);
        params.add(cap);
        return jdbc.query(BATTLE_LIST_SQL + " WHERE b.status = 'completed' AND b.section_id IN (" + SectionScope.placeholders(ids)
                + ") ORDER BY b.battle_date DESC, b.round_no DESC, b.id DESC LIMIT ?", BattleService::mapRow, params.toArray());
    }

    public List<BattleRow> myToday(CurrentUser student) {
        return jdbc.query(BATTLE_LIST_SQL + " WHERE b.battle_date = ? AND (b.player1_id = ? OR b.player2_id = ?) ORDER BY b.id",
                BattleService::mapRow, clock.today(), student.id(), student.id());
    }

    // ------------------------------------------------------------------ named battles (sets)

    private static final String SET_SQL =
            "SELECT bs.*, s.name AS section_name, "
                    + "(SELECT COUNT(*) FROM battles b WHERE b.set_id = bs.id) AS matches, "
                    + "(SELECT COUNT(*) FROM battles b WHERE b.set_id = bs.id AND b.status = 'completed') AS completed, "
                    + "(SELECT COUNT(*) FROM battles b WHERE b.set_id = bs.id AND b.status <> 'pending') AS started "
                    + "FROM battle_sets bs JOIN sections s ON s.id = bs.section_id ";

    private BattleSetDto mapSet(ResultSet rs) throws SQLException {
        long id = rs.getLong("id");
        List<BattleRow> rows = jdbc.query(BATTLE_LIST_SQL + " WHERE b.set_id = ? ORDER BY b.id", BattleService::mapRow, id);
        return new BattleSetDto(id, rs.getLong("section_id"), rs.getString("section_name"), rs.getString("name"),
                rs.getString("battle_date"), rs.getString("battle_time"), rs.getString("topic"), rs.getBoolean("random_topic"),
                rs.getInt("round_no"), rs.getBoolean("auto"), rs.getInt("matches"), rs.getInt("completed"),
                rs.getInt("started") > 0, rows, seriesById(rs.getLong("series_id"), rs.wasNull()));
    }

    /** The teacher's named battles, newest first, each with its matches. */
    public List<BattleSetDto> sets(CurrentUser teacher, String sectionId, Integer limit) {
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        int cap = Math.min(limit != null && limit > 0 ? limit : 30, 200);
        List<Object> params = new ArrayList<>(ids);
        params.add(cap);
        return jdbc.query(SET_SQL + "WHERE bs.section_id IN (" + SectionScope.placeholders(ids) + ") "
                + "ORDER BY bs.battle_date DESC, bs.round_no DESC, bs.id DESC LIMIT ?", (rs, i) -> mapSet(rs), params.toArray());
    }

    private BattleSetDto ownedSet(CurrentUser teacher, long setId) {
        List<BattleSetDto> rows = jdbc.query(SET_SQL + "WHERE bs.id = ? AND s.teacher_id = ?", (rs, i) -> mapSet(rs), setId, teacher.id());
        if (rows.isEmpty()) throw ApiException.notFound("Battle not found");
        return rows.get(0);
    }

    /**
     * Edit a named battle: its name and time any time; its topic ("" = a new random one) only while nobody has
     * played yet, since every match then gets new questions from the new topic. repeatDays changes the days its
     * repeating battle runs on (making it repeat if it didn't; [] finalizes it). Name, time and topic also apply
     * to the battles its repeating battle creates from now on (the topic even after this one was played).
     */
    @Transactional
    public BattleSetDto updateSet(CurrentUser teacher, long setId, UpdateSetRequest b) {
        BattleSetDto set = ownedSet(teacher, setId);
        SeriesDto series = set.series();
        String storedDays = b.repeatDays() != null ? BattleDays.toStored(b.repeatDays()) : null;   // validate first
        if (b.name() != null) {
            String name = cleanName(b.name());
            if (name.isEmpty()) throw ApiException.badRequest("Battle name cannot be empty");
            jdbc.update("UPDATE battle_sets SET name = ? WHERE id = ?", name, setId);
            if (series != null) jdbc.update("UPDATE battle_series SET name = ? WHERE id = ?", name, series.id());
        }
        if (b.battleTime() != null) {
            String time = b.battleTime().trim();
            if (!TIME.matcher(time).matches()) throw ApiException.badRequest("battleTime must be HH:mm (24-hour)");
            jdbc.update("UPDATE battle_sets SET battle_time = ? WHERE id = ?", time, setId);
            jdbc.update("UPDATE battles SET battle_time = ? WHERE set_id = ?", time, setId);
            if (series != null) jdbc.update("UPDATE battle_series SET battle_time = ? WHERE id = ?", time, series.id());
        }
        if (b.topic() != null) {
            String wanted = b.topic().trim();
            boolean same = wanted.isEmpty() ? set.randomTopic() : (!set.randomTopic() && wanted.equals(set.topic()));
            if (series != null) {
                if (!wanted.isEmpty()) pickTopic(set.sectionId(), wanted, false);   // must have questions
                jdbc.update("UPDATE battle_series SET topic = ? WHERE id = ?", wanted.isEmpty() ? null : wanted, series.id());
            }
            if (!same && !set.started()) {
                String topic = pickTopic(set.sectionId(), wanted, false);
                List<Long> pool = questionPool(set.sectionId(), topic);
                jdbc.update("UPDATE battle_sets SET topic = ?, random_topic = ? WHERE id = ?", topic, wanted.isEmpty(), setId);
                for (BattleRow r : set.battles()) {
                    jdbc.update("UPDATE battles SET topic = ? WHERE id = ?", topic, r.id());
                    jdbc.update("DELETE FROM battle_questions WHERE battle_id = ?", r.id());
                    drawQuestions(r.id(), pool);
                }
            } else if (!same && series == null) {
                throw ApiException.badRequest("The topic can't change once students have started playing this battle");
            }
        }
        if (storedDays != null) {
            if (series == null && !storedDays.isEmpty()) {
                // a one-time battle starts repeating; it already ran on its own date
                BattleSetDto now = ownedSet(teacher, setId);
                long seriesId = Jdbc.insertReturningId(jdbc,
                        "INSERT INTO battle_series (section_id, name, battle_time, topic, repeat_days, last_run_date) VALUES (?, ?, ?, ?, ?, ?)",
                        now.sectionId(), now.name(), now.battleTime(), now.randomTopic() ? null : now.topic(), storedDays, now.date());
                jdbc.update("UPDATE battle_sets SET series_id = ? WHERE id = ?", seriesId, setId);
            } else if (series != null) {
                if ("finalized".equals(series.status()) && !storedDays.isEmpty()) {
                    throw ApiException.badRequest("This repeating battle was finalized, so its days can't change");
                }
                if (storedDays.isEmpty()) jdbc.update("UPDATE battle_series SET status = 'finalized' WHERE id = ?", series.id());
                else jdbc.update("UPDATE battle_series SET repeat_days = ? WHERE id = ?", storedDays, series.id());
            }
        }
        return ownedSet(teacher, setId);
    }

    // ------------------------------------------------------------------ repeating battles (series)

    private static final String SERIES_SQL =
            "SELECT ser.*, s.name AS section_name FROM battle_series ser JOIN sections s ON s.id = ser.section_id ";

    private SeriesDto mapSeries(ResultSet rs) throws SQLException {
        String status = rs.getString("status");
        String days = rs.getString("repeat_days");
        String last = rs.getString("last_run_date");
        return new SeriesDto(rs.getLong("id"), rs.getLong("section_id"), rs.getString("section_name"), rs.getString("name"),
                rs.getString("battle_time"), rs.getString("topic"), BattleDays.toList(days), status,
                "active".equals(status) ? nextDate(days, last) : null, last);
    }

    private SeriesDto seriesById(long id, boolean isNull) {
        if (isNull) return null;
        List<SeriesDto> rows = jdbc.query(SERIES_SQL + "WHERE ser.id = ?", (rs, i) -> mapSeries(rs), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** The next day (today or later) a new battle will be created on, or null if none. */
    private String nextDate(String days, String lastRunDate) {
        LocalDate today = LocalDate.parse(clock.today());
        for (int d = 0; d <= 7; d++) {
            LocalDate day = today.plusDays(d);
            if (d == 0 && day.toString().equals(lastRunDate)) continue;   // today's already created
            if (BattleDays.includes(days, day.getDayOfWeek())) return day.toString();
        }
        return null;
    }

    /** The teacher's repeating battles: active and paused first, then finalized. */
    public List<SeriesDto> seriesList(CurrentUser teacher, String sectionId) {
        List<Long> ids = scope.teacherSectionIds(teacher, sectionId);
        return jdbc.query(SERIES_SQL + "WHERE ser.section_id IN (" + SectionScope.placeholders(ids) + ") "
                        + "ORDER BY CASE ser.status WHEN 'active' THEN 0 WHEN 'paused' THEN 1 ELSE 2 END, ser.id DESC",
                (rs, i) -> mapSeries(rs), ids.toArray());
    }

    /** pause (active only), resume (paused only) or finalize (stops it for good). */
    @Transactional
    public SeriesDto seriesAction(CurrentUser teacher, long seriesId, String action) {
        List<SeriesDto> rows = jdbc.query(SERIES_SQL + "WHERE ser.id = ? AND s.teacher_id = ?", (rs, i) -> mapSeries(rs), seriesId, teacher.id());
        if (rows.isEmpty()) throw ApiException.notFound("Repeating battle not found");
        SeriesDto ser = rows.get(0);
        String next;
        switch (action) {
            case "pause" -> {
                if (!"active".equals(ser.status())) throw ApiException.badRequest("Only an active repeating battle can be paused");
                next = "paused";
            }
            case "resume" -> {
                if (!"paused".equals(ser.status())) throw ApiException.badRequest("Only a paused repeating battle can be resumed");
                next = "active";
            }
            case "finalize" -> {
                if ("finalized".equals(ser.status())) throw ApiException.badRequest("This repeating battle is already finalized");
                next = "finalized";
            }
            default -> throw ApiException.notFound("Unknown action");
        }
        jdbc.update("UPDATE battle_series SET status = ? WHERE id = ?", next, seriesId);
        return seriesById(seriesId, false);
    }

    /**
     * For a student: the repeating battles of their classes that are active (with the next date) or paused, plus
     * ones finalized in the last week, so the app can show Upcoming / Paused / Finalized.
     */
    public List<SeriesDto> myUpcoming(CurrentUser student) {
        String weekAgo = LocalDate.parse(clock.today()).minusDays(7).toString();
        return jdbc.query(SERIES_SQL + "JOIN enrollments e ON e.section_id = ser.section_id AND e.student_id = ? "
                        + "WHERE ser.status <> 'finalized' OR ser.last_run_date >= ? "
                        + "ORDER BY CASE ser.status WHEN 'active' THEN 0 WHEN 'paused' THEN 1 ELSE 2 END, ser.id",
                (rs, i) -> mapSeries(rs), student.id(), weekAgo);
    }

    /**
     * Delete a named battle and all of its matches. Points won or lost in finished matches are given back
     * (streaks are not changed).
     */
    @Transactional
    public void deleteSet(CurrentUser teacher, long setId) {
        BattleSetDto set = ownedSet(teacher, setId);
        List<Map<String, Object>> done = jdbc.queryForList(
                "SELECT id, player1_id, player2_id, result, p1_points, p2_points FROM battles WHERE set_id = ? AND status = 'completed'", setId);
        for (Map<String, Object> m : done) {
            Long p1 = ((Number) m.get("PLAYER1_ID")).longValue();
            Long p2 = m.get("PLAYER2_ID") == null ? null : ((Number) m.get("PLAYER2_ID")).longValue();
            Integer d1 = m.get("P1_POINTS") == null ? null : ((Number) m.get("P1_POINTS")).intValue();
            Integer d2 = m.get("P2_POINTS") == null ? null : ((Number) m.get("P2_POINTS")).intValue();
            if (d1 == null && d2 == null) {
                // finished before point changes were recorded: work them out from the rules
                int[] est = estimatedPoints((String) m.get("RESULT"), p2 == null);
                d1 = est[0];
                d2 = est[1];
            }
            undoPoints(p1, set.sectionId(), d1 == null ? 0 : d1);
            if (p2 != null) undoPoints(p2, set.sectionId(), d2 == null ? 0 : d2);
        }
        jdbc.update("DELETE FROM battles WHERE set_id = ?", setId);   // answers and question lists go with them
        jdbc.update("DELETE FROM battle_sets WHERE id = ?", setId);
    }

    private void undoPoints(long studentId, long sectionId, int delta) {
        if (delta == 0) return;
        jdbc.update("UPDATE enrollments SET points = CASE WHEN points - ? < 0 THEN 0 ELSE points - ? END WHERE student_id = ? AND section_id = ?",
                delta, delta, studentId, sectionId);
    }

    private static int[] estimatedPoints(String result, boolean bot) {
        int win = bot ? GameRules.BOT_WIN_POINTS : GameRules.WIN_POINTS;
        int loss = bot ? GameRules.BOT_LOSS_POINTS : GameRules.LOSS_POINTS;
        if ("p1".equals(result)) return new int[] {win, -loss};
        if ("p2".equals(result)) return new int[] {-loss, win};
        return new int[] {0, 0};
    }

    // ------------------------------------------------------------------ matchmaking

    /**
     * Teacher runs random matchmaking for one section today, creating one named battle. Pairs enrolled students
     * at random (an odd one out plays the Practice Bot) and draws up to 10 questions per match from one topic:
     * the one chosen, or a random one when topic is "" (null = the section's saved topic). Generating again the
     * same day adds another battle on top of the earlier ones. The name, time, topic and repeat days chosen are
     * saved on the section, and the repeat days make the scheduler create a battle automatically on those days.
     */
    @Transactional
    public GenerateResult generate(CurrentUser teacher, Long sectionId, String battleTime, String topic, List<String> battleDays,
                                   String name) {
        Validation.required("sectionId", sectionId);
        SectionRow section = sections.getOwned(teacher, sectionId);
        String time = battleTime == null || battleTime.isBlank() ? section.battleTime() : battleTime.trim();
        if (!TIME.matcher(time).matches()) throw ApiException.badRequest("battleTime must be HH:mm (24-hour)");
        String wanted = topic != null ? topic.trim() : section.battleTopic() == null ? "" : section.battleTopic();
        if (battleDays != null) BattleDays.toStored(battleDays);   // validate before creating anything
        String cleanName = name == null ? null : cleanName(name);

        String date = clock.today();
        String days = battleDays != null ? BattleDays.toStored(battleDays) : "";
        Long seriesId = null;
        if (!days.isEmpty()) {
            // a repeating battle: today's battle now, then one on each repeat day (today's counts as done)
            seriesId = Jdbc.insertReturningId(jdbc,
                    "INSERT INTO battle_series (section_id, name, battle_time, topic, repeat_days, last_run_date) VALUES (?, ?, ?, ?, ?, ?)",
                    section.id(), "", time, wanted.isEmpty() ? null : wanted, days, date);
        }
        GenerateResult result = createSet(section.id(), date, time, wanted, cleanName, false, seriesId);
        if (seriesId != null) jdbc.update("UPDATE battle_series SET name = ? WHERE id = ?", result.name(), seriesId);

        jdbc.update("UPDATE sections SET battle_time = ? WHERE id = ?", time, section.id());   // the default time next time
        return result;
    }

    /**
     * Called by the scheduler: creates today's battle for every active repeating battle that runs on today's
     * weekday and hasn't run today. Returns how many were created.
     */
    @Transactional
    public int generateScheduled() {
        String date = clock.today();
        DayOfWeek day = LocalDate.parse(date).getDayOfWeek();
        List<Map<String, Object>> due = jdbc.queryForList(
                "SELECT id, section_id, name, battle_time, topic, repeat_days FROM battle_series "
                        + "WHERE status = 'active' AND (last_run_date IS NULL OR last_run_date <> ?)", date);
        int done = 0;
        for (Map<String, Object> s : due) {
            if (!BattleDays.includes((String) s.get("REPEAT_DAYS"), day)) continue;
            long id = ((Number) s.get("ID")).longValue();
            String topic = (String) s.get("TOPIC");
            try {
                createSet(((Number) s.get("SECTION_ID")).longValue(), date, (String) s.get("BATTLE_TIME"),
                        topic == null ? "" : topic, (String) s.get("NAME"), true, id);
                done++;
            } catch (ApiException e) {
                log.info("Skipped repeating battle {} today: {}", id, e.getMessage());
            }
            // marked either way, so one with no students or questions isn't retried every minute
            jdbc.update("UPDATE battle_series SET last_run_date = ? WHERE id = ?", date, id);
        }
        return done;
    }

    /** Topics of a section that have questions (a topic can be in several sections; its questions are shared). */
    private List<String> playableTopics(long sectionId) {
        return jdbc.queryForList(
                "SELECT DISTINCT t.name FROM topics t JOIN topic_sections ts ON ts.topic_id = t.id "
                        + "WHERE ts.section_id = ? AND EXISTS (SELECT 1 FROM questions q WHERE q.topic_id = t.id) ORDER BY t.name",
                String.class, sectionId);
    }

    private List<Long> questionPool(long sectionId, String topic) {
        return jdbc.queryForList(
                "SELECT q.id FROM questions q JOIN topic_sections ts ON ts.topic_id = q.topic_id "
                        + "WHERE ts.section_id = ? AND q.topic = ?", Long.class, sectionId, topic);
    }

    /**
     * The topic to use: the one asked for, or a random one when topic is "". When the asked-for topic has no
     * questions in the section, a scheduled run falls back to a random topic; a teacher's request is refused.
     */
    private String pickTopic(long sectionId, String topic, boolean scheduled) {
        List<String> topics = playableTopics(sectionId);
        if (topics.isEmpty()) throw ApiException.badRequest("Add questions to the question bank first");
        String chosen = topic;
        if (!chosen.isEmpty() && !topics.contains(chosen)) {
            if (!scheduled) throw ApiException.badRequest("The topic \"" + chosen + "\" has no questions in this section");
            chosen = "";
        }
        return chosen.isEmpty() ? topics.get(random.nextInt(topics.size())) : chosen;
    }

    private void drawQuestions(long battleId, List<Long> pool) {
        List<Long> picks = new ArrayList<>(pool);
        Collections.shuffle(picks, random);
        for (int k = 0; k < Math.min(GameRules.QUESTIONS_PER_BATTLE, picks.size()); k++) {
            jdbc.update("INSERT INTO battle_questions (battle_id, question_id, seq) VALUES (?, ?, ?)", battleId, picks.get(k), k + 1);
        }
    }

    /** Creates one named battle (with all its matches) for a section on a date. name null/blank = "Battle N". */
    private GenerateResult createSet(long sectionId, String date, String time, String topic, String name, boolean scheduled,
                                     Long seriesId) {
        List<Long> students = jdbc.queryForList("SELECT student_id FROM enrollments WHERE section_id = ?", Long.class, sectionId);
        if (students.isEmpty()) throw ApiException.badRequest("No students are enrolled in this section yet");

        String chosen = pickTopic(sectionId, topic, scheduled);
        List<Long> pool = questionPool(sectionId, chosen);

        Integer last = jdbc.queryForObject("SELECT COALESCE(MAX(round_no), 0) FROM battle_sets WHERE section_id = ? AND battle_date = ?",
                Integer.class, sectionId, date);
        int round = (last == null ? 0 : last) + 1;
        String setName = name == null || name.isBlank() ? "Battle " + round : name.trim();

        long setId = Jdbc.insertReturningId(jdbc,
                "INSERT INTO battle_sets (section_id, name, battle_date, battle_time, topic, random_topic, round_no, auto, series_id) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                sectionId, setName, date, time, chosen, topic.isEmpty(), round, scheduled, seriesId);

        List<Long> order = new ArrayList<>(students);
        Collections.shuffle(order, random);

        int created = 0;
        for (int i = 0; i < order.size(); i += 2) {
            Long p1 = order.get(i);
            Long p2 = i + 1 < order.size() ? order.get(i + 1) : null; // null = Practice Bot
            long battleId = Jdbc.insertReturningId(jdbc,
                    "INSERT INTO battles (section_id, set_id, player1_id, player2_id, battle_date, battle_time, round_no, topic, status) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'pending')",
                    sectionId, setId, p1, p2, date, time, round, chosen);
            drawQuestions(battleId, pool);
            created++;
        }
        return new GenerateResult(created, false, date, chosen, round, setId, setName);
    }

    private static String cleanName(String raw) {
        String name = raw.trim();
        if (name.length() > 120) throw ApiException.badRequest("Battle name must be 120 characters or fewer");
        return name;
    }

    // ------------------------------------------------------------------ battle detail

    private boolean isPaused(long battleId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM battles b JOIN battle_sets bs ON bs.id = b.set_id "
                + "JOIN battle_series ser ON ser.id = bs.series_id WHERE b.id = ? AND ser.status = 'paused'", Integer.class, battleId);
        return n != null && n > 0;
    }

    private record Scores(long p1, Long p2, int s1, int s2) {}

    private record BattleRaw(long id, long sectionId, long player1Id, Long player2Id, String status) {}

    private BattleRaw loadRaw(long battleId) {
        List<BattleRaw> rows = jdbc.query("SELECT id, section_id, player1_id, player2_id, status FROM battles WHERE id = ?",
                (rs, i) -> {
                    long p1 = rs.getLong("player1_id");
                    long second = rs.getLong("player2_id");
                    Long p2 = rs.wasNull() ? null : second;   // must be checked right after reading the column
                    return new BattleRaw(rs.getLong("id"), rs.getLong("section_id"), p1, p2, rs.getString("status"));
                }, battleId);
        if (rows.isEmpty()) throw ApiException.notFound("Battle not found");
        return rows.get(0);
    }

    public BattleRow rowById(long battleId) {
        return jdbc.query(BATTLE_LIST_SQL + " WHERE b.id = ?", BattleService::mapRow, battleId).get(0);
    }

    /** Battle + its questions. Correct answers are hidden from students until the battle is completed. */
    public Map<String, Object> detail(CurrentUser user, long battleId) {
        BattleRaw b = loadRaw(battleId);
        boolean isTeacher = false;
        if (user.isTeacher()) {
            Integer owns = jdbc.queryForObject("SELECT COUNT(*) FROM sections WHERE id = ? AND teacher_id = ?",
                    Integer.class, b.sectionId(), user.id());
            isTeacher = owns != null && owns > 0;
        }
        boolean isPlayer = user.id() == b.player1Id() || (b.player2Id() != null && user.id() == b.player2Id());
        if (!isTeacher && !isPlayer) throw ApiException.forbidden("You can't view this battle");

        boolean showAnswers = isTeacher || "completed".equals(b.status());
        List<Map<String, Object>> questions = jdbc.query(
                "SELECT q.id, q.text, q.choice_a, q.choice_b, q.choice_c, q.choice_d, q.correct_answer "
                        + "FROM battle_questions bq JOIN questions q ON q.id = bq.question_id WHERE bq.battle_id = ? ORDER BY bq.seq",
                (rs, i) -> {
                    Map<String, Object> q = new LinkedHashMap<>();
                    q.put("id", rs.getLong("id"));
                    q.put("text", rs.getString("text"));
                    Map<String, String> choices = new LinkedHashMap<>();
                    choices.put("A", rs.getString("choice_a"));
                    choices.put("B", rs.getString("choice_b"));
                    choices.put("C", rs.getString("choice_c"));
                    choices.put("D", rs.getString("choice_d"));
                    q.put("choices", choices);
                    if (showAnswers) q.put("correctAnswer", rs.getString("correct_answer"));
                    return q;
                }, battleId);

        BattleRow r = rowById(battleId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", r.id());
        out.put("sectionId", r.sectionId());
        out.put("date", r.date());
        out.put("topic", r.topic());
        out.put("status", r.status());
        out.put("statusLabel", r.statusLabel());
        out.put("result", r.result());
        out.put("player1Score", r.player1Score());
        out.put("player2Score", r.player2Score());
        out.put("player1", r.player1());
        out.put("player2", r.player2());
        out.put("winner", r.winner());
        out.put("name", r.setName());
        out.put("seriesStatus", r.seriesStatus());
        out.put("paused", "paused".equals(r.seriesStatus()) && !"completed".equals(r.status()));
        out.put("questions", questions);
        return out;
    }

    // ------------------------------------------------------------------ playing

    /**
     * Records one student's answers and scores them. When the opponent has also finished (or the opponent
     * is the Practice Bot) the battle is finalized: winner, per-class points (up for the winner, down for the loser) and streaks.
     */
    @Transactional
    public SubmitResponse submitAnswers(CurrentUser student, long battleId, List<AnswerItem> answers) {
        BattleRaw b = loadRaw(battleId);
        boolean isP1 = b.player1Id() == student.id();
        boolean isP2 = b.player2Id() != null && b.player2Id() == student.id();
        if (!isP1 && !isP2) throw ApiException.forbidden("You are not a player in this battle");
        if ("completed".equals(b.status())) throw ApiException.badRequest("This battle is already completed");
        if (isPaused(battleId)) throw ApiException.badRequest("This battle is paused by your teacher. Try again once it's resumed.");

        Integer already = jdbc.queryForObject("SELECT COUNT(*) FROM battle_answers WHERE battle_id = ? AND student_id = ?",
                Integer.class, battleId, student.id());
        if (already != null && already > 0) throw ApiException.badRequest("You already submitted your answers for this battle");
        if (answers == null || answers.isEmpty()) throw ApiException.badRequest("answers must be a non-empty array");

        Set<Long> allowed = new HashSet<>(jdbc.queryForList("SELECT question_id FROM battle_questions WHERE battle_id = ?", Long.class, battleId));
        Set<Long> seen = new HashSet<>();
        int score = 0;
        for (AnswerItem a : answers) {
            Long qid = a.questionId();
            if (qid == null || !allowed.contains(qid) || !seen.add(qid)) {
                throw ApiException.badRequest("Question " + qid + " does not belong to this battle (or was answered twice)");
            }
            String selected = a.selected() != null ? a.selected().toUpperCase() : null;
            String correctAnswer = jdbc.queryForObject("SELECT correct_answer FROM questions WHERE id = ?", String.class, qid);
            int correct = selected != null && selected.equals(correctAnswer) ? 1 : 0;
            score += correct;
            double time = a.timeTaken() != null ? Math.max(0, a.timeTaken()) : 0;
            jdbc.update("INSERT INTO battle_answers (battle_id, student_id, question_id, selected_answer, is_correct, time_taken) "
                    + "VALUES (?, ?, ?, ?, ?, ?)", battleId, student.id(), qid, selected, correct, time);
        }

        jdbc.update("UPDATE battles SET " + (isP1 ? "player1_score" : "player2_score") + " = ?, status = 'in_progress' WHERE id = ?",
                score, battleId);

        if (b.player2Id() == null) {
            // Practice Bot answers 50-90% of the questions correctly
            int botScore = (int) Math.round(allowed.size() * (0.5 + random.nextDouble() * 0.4));
            jdbc.update("UPDATE battles SET player2_score = ? WHERE id = ?", botScore, battleId);
        }

        Long opponentId = isP1 ? b.player2Id() : (Long) b.player1Id();
        boolean opponentDone = opponentId == null;
        if (!opponentDone) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM battle_answers WHERE battle_id = ? AND student_id = ?",
                    Integer.class, battleId, opponentId);
            opponentDone = n != null && n > 0;
        }
        if (opponentDone) finalizeBattle(battleId);

        return new SubmitResponse(score, allowed.size(), rowById(battleId));
    }

    /**
     * Higher score wins. A tie between two students is broken by faster total time, otherwise it is a draw.
     * The winner gains points in that class and a streak +1; the loser loses points in that class and their streak resets.
     */
    private void finalizeBattle(long battleId) {
        Scores sc = jdbc.query(
                "SELECT player1_id, player2_id, player1_score, player2_score FROM battles WHERE id = ?",
                (rs, i) -> {
                    long second = rs.getLong("player2_id");
                    Long p2id = rs.wasNull() ? null : second;
                    return new Scores(rs.getLong("player1_id"), p2id, rs.getInt("player1_score"), rs.getInt("player2_score"));
                }, battleId).get(0);
        long p1 = sc.p1();
        Long p2 = sc.p2();
        int s1 = sc.s1();
        int s2 = sc.s2();

        String result;
        if (s1 > s2) result = "p1";
        else if (s2 > s1) result = "p2";
        else if (p2 != null) {
            double t1 = totalTime(battleId, p1);
            double t2 = totalTime(battleId, p2);
            result = t1 < t2 ? "p1" : t2 < t1 ? "p2" : "draw";
        } else result = "draw";

        Long winnerId = "p1".equals(result) ? (Long) p1 : "p2".equals(result) ? p2 : null;
        jdbc.update("UPDATE battles SET result = ?, winner_id = ?, status = 'completed' WHERE id = ?", result, winnerId, battleId);

        long sectionId = jdbc.queryForObject("SELECT section_id FROM battles WHERE id = ?", Long.class, battleId);
        boolean botBattle = p2 == null;
        int d1 = 0;   // points each player gained (+) or lost (-), saved so deleting the battle can undo them
        int d2 = 0;
        if (winnerId != null) {
            // points belong to the class the battle was played in
            int win = botBattle ? GameRules.BOT_WIN_POINTS : GameRules.WIN_POINTS;
            jdbc.update("UPDATE enrollments SET points = points + ? WHERE student_id = ? AND section_id = ?", win, winnerId, sectionId);
            jdbc.update("UPDATE users SET streak = streak + 1 WHERE id = ?", winnerId);
            if (winnerId == p1) d1 = win; else d2 = win;
        }
        if (!"draw".equals(result)) {
            int loss = botBattle ? GameRules.BOT_LOSS_POINTS : GameRules.LOSS_POINTS;
            for (Long id : new Long[] {p1, p2}) {
                if (id != null && !id.equals(winnerId)) {
                    // the loser drops points (never below 0), so their rank can go down
                    Integer had = jdbc.queryForObject("SELECT COALESCE(MAX(points), 0) FROM enrollments WHERE student_id = ? AND section_id = ?",
                            Integer.class, id, sectionId);
                    int lost = Math.min(loss, had == null ? 0 : had);
                    jdbc.update("UPDATE enrollments SET points = points - ? WHERE student_id = ? AND section_id = ?", lost, id, sectionId);
                    jdbc.update("UPDATE users SET streak = 0 WHERE id = ?", id);
                    if (id == p1) d1 = -lost; else d2 = -lost;
                }
            }
        }
        jdbc.update("UPDATE battles SET p1_points = ?, p2_points = ? WHERE id = ?", d1, d2, battleId);
    }

    private double totalTime(long battleId, long studentId) {
        Double t = jdbc.queryForObject("SELECT COALESCE(SUM(time_taken), 0) FROM battle_answers WHERE battle_id = ? AND student_id = ?",
                Double.class, battleId, studentId);
        return t == null ? 0 : t;
    }
}
