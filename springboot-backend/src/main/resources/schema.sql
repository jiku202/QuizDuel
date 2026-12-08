-- QuizDuel schema (follows the project ERD). Safe to run on every start.

CREATE TABLE IF NOT EXISTS users (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  name           VARCHAR(120) NOT NULL,
  email          VARCHAR(190) NOT NULL UNIQUE,
  password_hash  VARCHAR(100) NOT NULL,
  role           VARCHAR(10)  NOT NULL CHECK (role IN ('teacher','student')),
  school         VARCHAR(160),
  total_points   INT NOT NULL DEFAULT 0,
  streak         INT NOT NULL DEFAULT 0,
  created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS sections (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  teacher_id       BIGINT NOT NULL,
  name             VARCHAR(120) NOT NULL,
  grade_level      VARCHAR(40)  NOT NULL DEFAULT 'Grade 3',
  subject          VARCHAR(80)  NOT NULL DEFAULT 'Araling Panlipunan',
  join_code        VARCHAR(12)  NOT NULL UNIQUE,
  battle_time      VARCHAR(5)   NOT NULL DEFAULT '15:00',
  weekend_battles  BOOLEAN NOT NULL DEFAULT FALSE,
  created_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (teacher_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS enrollments (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id  BIGINT NOT NULL,
  section_id  BIGINT NOT NULL,
  joined_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (student_id, section_id),
  FOREIGN KEY (student_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS topics (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  section_id  BIGINT NOT NULL,
  name        VARCHAR(120) NOT NULL,
  created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (section_id, name),
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS questions (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  section_id      BIGINT NOT NULL,
  topic           VARCHAR(120) NOT NULL,
  text            VARCHAR(1000) NOT NULL,
  choice_a        VARCHAR(300) NOT NULL,
  choice_b        VARCHAR(300) NOT NULL,
  choice_c        VARCHAR(300) NOT NULL,
  choice_d        VARCHAR(300) NOT NULL,
  correct_answer  VARCHAR(1) NOT NULL CHECK (correct_answer IN ('A','B','C','D')),
  difficulty      VARCHAR(10) NOT NULL DEFAULT 'Easy' CHECK (difficulty IN ('Easy','Medium','Hard')),
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS battles (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  section_id     BIGINT NOT NULL,
  player1_id     BIGINT NOT NULL,
  player2_id     BIGINT,                      -- NULL = Practice Bot
  battle_date    VARCHAR(10) NOT NULL,        -- YYYY-MM-DD
  topic          VARCHAR(120),
  player1_score  INT NOT NULL DEFAULT 0,
  player2_score  INT NOT NULL DEFAULT 0,
  result         VARCHAR(5) CHECK (result IN ('p1','p2','draw')),
  winner_id      BIGINT,
  status         VARCHAR(12) NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','in_progress','completed')),
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE,
  FOREIGN KEY (player1_id) REFERENCES users(id),
  FOREIGN KEY (player2_id) REFERENCES users(id),
  FOREIGN KEY (winner_id)  REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS battle_questions (
  battle_id    BIGINT NOT NULL,
  question_id  BIGINT NOT NULL,
  seq          INT NOT NULL,
  PRIMARY KEY (battle_id, question_id),
  FOREIGN KEY (battle_id)   REFERENCES battles(id)   ON DELETE CASCADE,
  FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS battle_answers (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  battle_id        BIGINT NOT NULL,
  student_id       BIGINT NOT NULL,
  question_id      BIGINT NOT NULL,
  selected_answer  VARCHAR(1),
  is_correct       INT NOT NULL DEFAULT 0,
  time_taken       DOUBLE NOT NULL DEFAULT 0,
  UNIQUE (battle_id, student_id, question_id),
  FOREIGN KEY (battle_id)   REFERENCES battles(id)   ON DELETE CASCADE,
  FOREIGN KEY (student_id)  REFERENCES users(id),
  FOREIGN KEY (question_id) REFERENCES questions(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS badges (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  name              VARCHAR(80) NOT NULL UNIQUE,
  description       VARCHAR(255),
  points_threshold  INT                         -- NULL = manual/custom badge
);

CREATE TABLE IF NOT EXISTS user_badges (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT NOT NULL,
  badge_id     BIGINT NOT NULL,
  date_earned  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (user_id, badge_id),
  FOREIGN KEY (user_id)  REFERENCES users(id)  ON DELETE CASCADE,
  FOREIGN KEY (badge_id) REFERENCES badges(id) ON DELETE CASCADE
);

-- Points are kept per class (one row per student per section), and ranks come from them.
ALTER TABLE enrollments ADD COLUMN IF NOT EXISTS points INT NOT NULL DEFAULT 0;

-- One-time move of the old per-user total into the student's classes (a no-op once users.total_points is 0).
UPDATE enrollments SET points = (SELECT u.total_points FROM users u WHERE u.id = enrollments.student_id)
  WHERE points = 0 AND student_id IN (SELECT id FROM users WHERE total_points > 0);
UPDATE users SET total_points = 0 WHERE total_points > 0;

-- Time of day a generated battle is scheduled for.
ALTER TABLE battles ADD COLUMN IF NOT EXISTS battle_time VARCHAR(5);

-- Repeating battles: the days a section's battles are generated automatically ("MON,WED,FRI"; empty = no repeat),
-- the topic they use (NULL = a random topic each time) and the last day they were generated.
ALTER TABLE sections ADD COLUMN IF NOT EXISTS battle_days VARCHAR(30) NOT NULL DEFAULT '';
ALTER TABLE sections ADD COLUMN IF NOT EXISTS battle_topic VARCHAR(120);
ALTER TABLE sections ADD COLUMN IF NOT EXISTS last_auto_date VARCHAR(10);

-- Generating again on the same day adds a new round instead of replacing the earlier one.
ALTER TABLE battles ADD COLUMN IF NOT EXISTS round_no INT NOT NULL DEFAULT 1;

-- ---------- Named battles ----------
-- Each time battles are generated they form one named battle (a set of matches) that can be edited or deleted.
CREATE TABLE IF NOT EXISTS battle_sets (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  section_id   BIGINT NOT NULL,
  name         VARCHAR(120) NOT NULL,
  battle_date  VARCHAR(10) NOT NULL,
  battle_time  VARCHAR(5)  NOT NULL,
  topic        VARCHAR(120),
  random_topic BOOLEAN NOT NULL DEFAULT FALSE,
  round_no     INT NOT NULL DEFAULT 1,
  auto         BOOLEAN NOT NULL DEFAULT FALSE,
  created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE
);
ALTER TABLE battles ADD COLUMN IF NOT EXISTS set_id BIGINT;
-- points each player gained (+) or lost (-) when the match finished, so deleting a battle can undo them
ALTER TABLE battles ADD COLUMN IF NOT EXISTS p1_points INT;
ALTER TABLE battles ADD COLUMN IF NOT EXISTS p2_points INT;
-- name repeating battles get
ALTER TABLE sections ADD COLUMN IF NOT EXISTS battle_name VARCHAR(120);

-- One-time: battles from before named battles get one battle per section, day and round.
INSERT INTO battle_sets (section_id, name, battle_date, battle_time, topic, round_no)
  SELECT b.section_id, CONCAT('Round ', b.round_no), b.battle_date, COALESCE(MIN(b.battle_time), '15:00'), MIN(b.topic), b.round_no
  FROM battles b WHERE b.set_id IS NULL GROUP BY b.section_id, b.battle_date, b.round_no;
UPDATE battles b SET set_id = (SELECT MAX(s.id) FROM battle_sets s
    WHERE s.section_id = b.section_id AND s.battle_date = b.battle_date AND s.round_no = b.round_no)
  WHERE b.set_id IS NULL;

-- ---------- Topics shared by several sections ----------
-- A topic can be in several sections; its questions are shared by all of them.
-- topics.section_id / questions.section_id are the "home" section, always one of the topic's sections.
CREATE TABLE IF NOT EXISTS topic_sections (
  topic_id    BIGINT NOT NULL,
  section_id  BIGINT NOT NULL,
  PRIMARY KEY (topic_id, section_id),
  FOREIGN KEY (topic_id)   REFERENCES topics(id)   ON DELETE CASCADE,
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE
);
ALTER TABLE questions ADD COLUMN IF NOT EXISTS topic_id BIGINT;

-- ---------- Repeating battles, one schedule per named battle ----------
-- A repeating battle: every week on repeat_days a new named battle (battle_sets row) is created from it.
-- status: active = repeating; paused = on hold (no new battles, its unplayed matches can't be played);
-- finalized = stopped for good (no new battles; matches already created can still be finished).
CREATE TABLE IF NOT EXISTS battle_series (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  section_id     BIGINT NOT NULL,
  name           VARCHAR(120) NOT NULL,
  battle_time    VARCHAR(5)   NOT NULL,
  topic          VARCHAR(120),                -- NULL = a random topic each time
  repeat_days    VARCHAR(30)  NOT NULL,       -- "MON,WED,FRI"
  status         VARCHAR(10)  NOT NULL DEFAULT 'active' CHECK (status IN ('active','paused','finalized')),
  last_run_date  VARCHAR(10),
  created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  FOREIGN KEY (section_id) REFERENCES sections(id) ON DELETE CASCADE
);
ALTER TABLE battle_sets ADD COLUMN IF NOT EXISTS series_id BIGINT;

-- One-time: a section-wide repeat schedule (from before) becomes a repeating battle of that section.
INSERT INTO battle_series (section_id, name, battle_time, topic, repeat_days, last_run_date)
  SELECT id, COALESCE(battle_name, 'Battle'), battle_time, battle_topic, battle_days, last_auto_date FROM sections WHERE battle_days <> '';
UPDATE sections SET battle_days = '' WHERE battle_days <> '';
