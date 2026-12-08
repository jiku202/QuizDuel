import { useState } from "react";
import Card from "../components/ui/Card";
import StateMessage from "../components/ui/StateMessage";
import SectionPicker from "../components/ui/SectionPicker";
import KebabMenu from "../components/ui/KebabMenu";
import Pager from "../components/ui/Pager";
import ConfirmDialog from "../components/ui/ConfirmDialog";
import Notice from "../components/ui/Notice";
import SortControl, { BY_NEWEST, alpha } from "../components/ui/SortControl";
import EmptyState from "../components/ui/EmptyState";
import Pill from "../components/ui/Pill";
import Modal from "../components/ui/Modal";
import { DIFFICULTY_TONE } from "../utils/badges";
import { useSort } from "../hooks/useSort";
import { useApi } from "../hooks/useApi";
import { api } from "../services/api";

const PAGE_SIZE = 10;

const EMPTY_Q = { topic: "", text: "", A: "", B: "", C: "", D: "", correctAnswer: "A", difficulty: "Easy" };
const TOPIC_SORTS = [
  ...BY_NEWEST,
  ...alpha("name"),
  { label: "Most questions", key: "questionCount", dir: "desc" },
  { label: "Fewest questions", key: "questionCount", dir: "asc" },
  { label: "By section (A–Z)", key: "sectionName", dir: "asc" },
];
const QUESTION_SORTS = [
  ...BY_NEWEST,
  ...alpha("text"),
  { label: "Easiest first", key: "difficulty", dir: "asc" },
  { label: "Hardest first", key: "difficulty", dir: "desc" },
];
const DIFFICULTY_ORDER = { Easy: 1, Medium: 2, Hard: 3 };
const EMPTY_TOPIC = { name: "", sectionIds: [] };

// Checkboxes for the sections a topic is in (its questions are shared by all of them).
function SectionChecks({ sections, value, onChange }) {
  const toggle = (id) => onChange(value.includes(id) ? value.filter((x) => x !== id) : [...value, id]);
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
      {sections.map((s) => (
        <label key={s.id} className="check">
          <input type="checkbox" checked={value.includes(s.id)} onChange={() => toggle(s.id)} />
          <span>{s.name}</span>
        </label>
      ))}
    </div>
  );
}

// Returns the rows for the current page plus the (clamped) page number.
function paginate(rows, page) {
  const pages = Math.max(1, Math.ceil(rows.length / PAGE_SIZE));
  const current = Math.min(Math.max(page, 1), pages);
  return { rows: rows.slice((current - 1) * PAGE_SIZE, current * PAGE_SIZE), page: current, pages };
}

export default function QuestionBank() {
  const sections = useApi(() => api.getSections());

  const [sectionId, setSectionId] = useState(""); // "" = all sections
  const [message, setMessage] = useState({ type: "", text: "" });
  const [confirm, setConfirm] = useState(null); // { title, body, label, run }

  // topics
  const [topicPage, setTopicPage] = useState(1);
  const [showTopicForm, setShowTopicForm] = useState(false);
  const [topicForm, setTopicForm] = useState(EMPTY_TOPIC);
  const [editingTopic, setEditingTopic] = useState(null); // { topic, name, sectionIds, error }
  const [openTopicId, setOpenTopicId] = useState(null); // questions only show for the opened topic

  // questions
  const [questionPage, setQuestionPage] = useState(1);
  const [showForm, setShowForm] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [form, setForm] = useState(EMPTY_Q);
  const [formError, setFormError] = useState("");

  const sectionList = sections.data || [];

  // every topic of every section; the picked section only filters what is shown
  const topics = useApi(() => api.listTopics(""));
  const allTopics = !topics.loading && topics.data ? topics.data : [];
  const topicList = sectionId ? allTopics.filter((t) => t.sections.some((s) => String(s.id) === sectionId)) : allTopics;
  const openTopic = allTopics.find((t) => t.id === openTopicId);
  const topicSort = useSort(topicList, "sectionName", "asc");

  const questions = useApi(
    () => (openTopic ? api.getQuestions({ topicId: openTopic.id }) : Promise.resolve([])),
    [openTopic?.id, openTopic?.name]
  );

  const questionList = !questions.loading && questions.data ? questions.data : [];
  const questionSort = useSort(questionList, "id", "asc", { difficulty: (q) => DIFFICULTY_ORDER[q.difficulty] ?? 9 });

  const topicsView = paginate(topicSort.sorted, topicPage);
  const questionsView = paginate(questionSort.sorted, questionPage);


  const notify = (type, text) => setMessage({ type, text });
  const clearMessage = () => setMessage({ type: "", text: "" });
  const update = (key) => (e) => setForm({ ...form, [key]: e.target.value });

  function closeQuestionForm() {
    setShowForm(false);
    setEditingId(null);
    setFormError("");
  }

  function pickSection(id) {
    setSectionId(id);
    setOpenTopicId(null);
    setTopicPage(1);
    setShowTopicForm(false);
    closeQuestionForm();
    clearMessage();
  }

  function toggleTopic(t) {
    closeQuestionForm();
    setQuestionPage(1);
    setOpenTopicId(t.id === openTopicId ? null : t.id);
  }

  const sectionNames = (t) => t.sections.map((s) => s.name).join(", ");

  // ---------- topics: create / edit (name + sections) / delete ----------
  function toggleTopicForm() {
    setShowTopicForm(!showTopicForm);
    // a new topic starts in the section being viewed (or the first one)
    const start = sectionId ? Number(sectionId) : sectionList[0]?.id;
    setTopicForm({ ...EMPTY_TOPIC, sectionIds: start ? [start] : [] });
    clearMessage();
  }

  async function handleAddTopic(e) {
    e.preventDefault();
    try {
      const t = await api.createTopic({ name: topicForm.name, sectionIds: topicForm.sectionIds });
      setShowTopicForm(false);
      setTopicForm(EMPTY_TOPIC);
      notify("success", `Topic "${t.name}" added to ${sectionNames(t)}.`);
      topics.reload();
      setTopicPage(1);
    } catch (err) {
      notify("error", err.message);
    }
  }

  function openEditTopic(t) {
    clearMessage();
    setEditingTopic({ topic: t, name: t.name, sectionIds: t.sections.map((s) => s.id), error: "" });
  }

  async function handleEditTopic(e) {
    e.preventDefault();
    const { topic, name, sectionIds } = editingTopic;
    try {
      const saved = await api.updateTopic(topic.id, { name, sectionIds });
      setEditingTopic(null);
      notify("success", `Topic "${saved.name}" saved — in ${sectionNames(saved)}.`);
      topics.reload();
      questions.reload();
    } catch (err) {
      setEditingTopic({ ...editingTopic, error: err.message });
    }
  }

  function askDeleteTopic(t) {
    setConfirm({
      title: "Delete topic?",
      label: "Delete",
      body:
        (t.questionCount
          ? `"${t.name}" and its ${t.questionCount} question${t.questionCount > 1 ? "s" : ""} will be permanently deleted`
          : `"${t.name}" will be permanently deleted`) +
        (t.sections.length > 1 ? ` from all ${t.sections.length} sections it's in (${sectionNames(t)}).` : "."),
      run: async () => {
        await api.deleteTopic(t.id);
        if (openTopicId === t.id) setOpenTopicId(null);
        notify("success", `Topic "${t.name}" deleted.`);
        topics.reload();
      },
    });
  }

  // ---------- questions: create / edit (move) / delete ----------
  function openNew() {
    setEditingId(null);
    setForm({ ...EMPTY_Q, topicId: openTopic.id });
    setFormError("");
    setShowForm(true);
  }

  function openEdit(q) {
    setEditingId(q.id);
    setForm({
      topicId: q.topicId ?? openTopic.id,
      text: q.text,
      ...q.choices,
      correctAnswer: q.correctAnswer,
      difficulty: q.difficulty,
    });
    setFormError("");
    setShowForm(true);
  }

  async function handleSaveQuestion(e) {
    e.preventDefault();
    setFormError("");
    const body = {
      topicId: Number(form.topicId), // new questions always go into the opened topic; edits may move it
      text: form.text,
      choices: { A: form.A, B: form.B, C: form.C, D: form.D },
      correctAnswer: form.correctAnswer,
      difficulty: form.difficulty,
    };
    try {
      if (editingId) {
        await api.updateQuestion(editingId, body);
        const moved = allTopics.find((x) => x.id === Number(form.topicId));
        if (moved && moved.id !== openTopic.id) notify("success", `Question moved to "${moved.name}".`);
      } else {
        await api.createQuestion(body);
      }
      closeQuestionForm();
      questions.reload();
      topics.reload();
    } catch (err) {
      setFormError(err.message);
    }
  }

  function askDeleteQuestion(q) {
    setConfirm({
      title: "Delete question?",
      label: "Delete",
      body: `"${q.text}" will be permanently deleted.`,
      run: async () => {
        await api.deleteQuestion(q.id);
        questions.reload();
        topics.reload();
      },
    });
  }

  async function runConfirm() {
    const { run } = confirm;
    setConfirm(null);
    try {
      await run();
    } catch (err) {
      notify("error", err.message);
    }
  }

  // a question can move to any topic that shares a section with its current topic
  const moveTargets = openTopic
    ? allTopics.filter((x) => x.id === openTopic.id || x.sections.some((s) => openTopic.sections.some((o) => o.id === s.id)))
    : [];

  return (
    <div className="page">
      <div className="section-head">
        <h3>Question Bank</h3>
        {sectionList.length > 0 && (
          <button className={"btn " + (showTopicForm ? "" : "solid")} onClick={toggleTopicForm}>
            {showTopicForm ? "Cancel" : "＋ Add Topic"}
          </button>
        )}
      </div>

      <StateMessage loading={sections.loading && !sections.data} error={sections.error} />
      {sections.data && sectionList.length === 0 && (
        <div className="notice">Create a section first (Sections page), then add topics and questions to it.</div>
      )}
      <Notice message={message} onClose={clearMessage} />

      {sectionList.length > 0 && (
        <div className="toolbar">
          <label style={{ margin: 0 }}>Section</label>
          <SectionPicker allowAll sections={sectionList} value={sectionId} onChange={pickSection} />
          {topicList.length > 1 && (
            <SortControl
              label="Sort topics"
              options={TOPIC_SORTS}
              sort={topicSort.sort}
              onChange={(s) => { topicSort.setSort(s); setTopicPage(1); }}
            />
          )}
        </div>
      )}

      {showTopicForm && (
        <Card title="Add Topic">
          <form onSubmit={handleAddTopic}>
            <div className="field">
              <label>Topic name</label>
              <input type="text" placeholder="e.g. Filipino Heroes" value={topicForm.name} maxLength={120}
                onChange={(e) => setTopicForm({ ...topicForm, name: e.target.value })} required autoFocus />
            </div>
            <div className="field">
              <label>Sections</label>
              <SectionChecks sections={sectionList} value={topicForm.sectionIds}
                onChange={(ids) => setTopicForm({ ...topicForm, sectionIds: ids })} />
              <div className="hint">The topic's questions are shared by every section you tick.</div>
            </div>
            <button className="btn solid" type="submit" disabled={topicForm.sectionIds.length === 0}>
              Add Topic
            </button>
          </form>
        </Card>
      )}

      <StateMessage loading={topics.loading && !topics.data} error={topics.error} />
      {!topics.loading && topics.data && topicList.length === 0 && (
        <EmptyState icon="📚" title={sectionId ? "No topics in this section yet" : "No topics yet"}>
          Click "+ Add Topic" to create one, then fill it with questions.
        </EmptyState>
      )}

      <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
        {topicsView.rows.map((t) => {
          const isOpen = t.id === openTopicId;
          return (
            <div key={t.id} className={"topic-item" + (isOpen ? " open" : "")}>
              <div className="topic-row" onClick={() => toggleTopic(t)} style={{ flexWrap: "wrap" }}>
                <span className="t-arrow">{isOpen ? "▾" : "▸"}</span>
                <span className="t-name">{t.name}</span>
                {t.sections.map((s) => (
                  <span key={s.id} className="t-sec">🏫 {s.name}</span>
                ))}
                <span className="pill teal t-count">{t.questionCount} question{t.questionCount === 1 ? "" : "s"}</span>
                <KebabMenu
                  items={[
                    { label: "Edit topic", onClick: () => openEditTopic(t) },
                    { label: "Delete", danger: true, onClick: () => askDeleteTopic(t) },
                  ]}
                />
              </div>

              {/* Questions: only visible once the topic row is clicked */}
              {isOpen && (
                <div className="topic-body">
                  <div className="body-head">
                    <strong style={{ fontSize: 13 }}>
                      Questions in {t.name}
                      {t.sections.length > 1 && <span className="muted" style={{ fontWeight: 500 }}> · shared by {sectionNames(t)}</span>}
                    </strong>
                    {!showForm && (
                      <button className="btn solid small" onClick={openNew}>+ Add Question</button>
                    )}
                  </div>
                  {questionList.length > 1 && (
                    <SortControl
                      label="Sort questions"
                      options={QUESTION_SORTS}
                      sort={questionSort.sort}
                      onChange={(s) => { questionSort.setSort(s); setQuestionPage(1); }}
                    />
                  )}

                  {showForm && (
                    <Card title={editingId ? "Edit Question" : `New Question — ${t.name}`}>
                      {formError && <div className="notice error" style={{ marginBottom: 10 }}>{formError}</div>}
                      <form onSubmit={handleSaveQuestion}>
                        {editingId && (
                          <div className="field">
                            <label>Topic (change to move this question)</label>
                            <select value={form.topicId} onChange={update("topicId")}>
                              {moveTargets.map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}
                            </select>
                          </div>
                        )}
                        <div className="field">
                          <label>Question</label>
                          <textarea rows="2" placeholder="Enter the question..." value={form.text} onChange={update("text")} required></textarea>
                        </div>
                        <div className="row">
                          <div className="col field"><label>Answer A</label><input type="text" value={form.A} onChange={update("A")} required /></div>
                          <div className="col field"><label>Answer B</label><input type="text" value={form.B} onChange={update("B")} required /></div>
                        </div>
                        <div className="row">
                          <div className="col field"><label>Answer C</label><input type="text" value={form.C} onChange={update("C")} required /></div>
                          <div className="col field"><label>Answer D</label><input type="text" value={form.D} onChange={update("D")} required /></div>
                        </div>
                        <div className="row">
                          <div className="col field">
                            <label>Correct Answer</label>
                            <select value={form.correctAnswer} onChange={update("correctAnswer")}>
                              {["A", "B", "C", "D"].map((l) => <option key={l}>{l}</option>)}
                            </select>
                          </div>
                          <div className="col field">
                            <label>Difficulty</label>
                            <select value={form.difficulty} onChange={update("difficulty")}>
                              {["Easy", "Medium", "Hard"].map((d) => <option key={d}>{d}</option>)}
                            </select>
                          </div>
                        </div>
                        <div className="toolbar">
                          <button className="btn solid" type="submit">Save</button>
                          <button className="btn" type="button" onClick={closeQuestionForm}>Cancel</button>
                        </div>
                      </form>
                    </Card>
                  )}

                  <StateMessage loading={questions.loading} error={questions.error} />
                  {!questions.loading && questions.data && questionList.length === 0 && (
                    <EmptyState icon="❓" title="No questions yet">Click "+ Add Question" to write the first one for this topic.</EmptyState>
                  )}

                  {questionsView.rows.map((q) => (
                    <div key={q.id} className="qrow">
                      <div>
                        <div>{q.text}</div>
                        <div className="meta"><Pill tone={DIFFICULTY_TONE[q.difficulty]}>{q.difficulty}</Pill><Pill tone="teal">✔ Answer {q.correctAnswer}</Pill></div>
                      </div>
                      <div style={{ display: "flex", gap: 6 }}>
                        <button className="btn small" onClick={() => openEdit(q)}>Edit</button>
                        <button className="btn small" onClick={() => askDeleteQuestion(q)}>Delete</button>
                      </div>
                    </div>
                  ))}
                  <Pager page={questionsView.page} pages={questionsView.pages} onChange={setQuestionPage} />
                </div>
              )}
            </div>
          );
        })}
      </div>

      <Pager page={topicsView.page} pages={topicsView.pages} onChange={setTopicPage} />

      {editingTopic && (
        <Modal title={`Edit topic — ${editingTopic.topic.name}`} onClose={() => setEditingTopic(null)} width={440}>
          <form onSubmit={handleEditTopic}>
            {editingTopic.error && <div className="notice error" style={{ marginBottom: 10 }}>{editingTopic.error}</div>}
            <div className="field">
              <label>Topic name</label>
              <input type="text" value={editingTopic.name} maxLength={120} required autoFocus
                onChange={(e) => setEditingTopic({ ...editingTopic, name: e.target.value })} />
            </div>
            <div className="field">
              <label>Sections</label>
              <SectionChecks sections={sectionList} value={editingTopic.sectionIds}
                onChange={(ids) => setEditingTopic({ ...editingTopic, sectionIds: ids })} />
              <div className="hint">
                Its {editingTopic.topic.questionCount} question{editingTopic.topic.questionCount === 1 ? " is" : "s are"} shared by every
                section ticked here. Unticking a section only removes the topic from that section — the questions stay.
              </div>
            </div>
            <div className="actions">
              <button type="button" className="btn" onClick={() => setEditingTopic(null)}>Cancel</button>
              <button type="submit" className="btn solid" disabled={editingTopic.sectionIds.length === 0}>Save</button>
            </div>
          </form>
        </Modal>
      )}

      {confirm && (
        <ConfirmDialog title={confirm.title} confirmLabel={confirm.label} onConfirm={runConfirm} onCancel={() => setConfirm(null)}>
          {confirm.body}
        </ConfirmDialog>
      )}
    </div>
  );
}
