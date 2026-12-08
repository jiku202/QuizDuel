import { useState } from "react";
import Card from "../components/ui/Card";
import StateMessage from "../components/ui/StateMessage";
import SectionPicker from "../components/ui/SectionPicker";
import Modal from "../components/ui/Modal";
import ConfirmDialog from "../components/ui/ConfirmDialog";
import KebabMenu from "../components/ui/KebabMenu";
import Notice from "../components/ui/Notice";
import Pager from "../components/ui/Pager";
import SortTh from "../components/ui/SortTh";
import EmptyState from "../components/ui/EmptyState";
import Pill from "../components/ui/Pill";
import DayPicker, { describeDays } from "../components/ui/DayPicker";
import { Person } from "../components/ui/Avatar";
import { statusTone } from "../utils/badges";
import { useSort } from "../hooks/useSort";
import { useApi } from "../hooks/useApi";
import { api } from "../services/api";
import { formatTime } from "../utils/formatTime";

const SETS_PER_PAGE = 5;

const SERIES_STATUS = {
  active: { tone: "green", label: "🔁 Repeating" },
  paused: { tone: "gold", label: "⏸ Paused" },
  finalized: { tone: "", label: "🏁 Finalized" },
};

function SeriesPill({ series }) {
  if (!series) return null;
  const st = SERIES_STATUS[series.status] || SERIES_STATUS.active;
  return <Pill tone={st.tone}>{st.label}</Pill>;
}

function prettyDate(date, today) {
  if (!date) return "";
  if (date === today) return "today";
  const d = new Date(date + "T00:00:00");
  return d.toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" });
}

function localToday() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

// Topic dropdown: random, or one of the section's topics that has questions.
function TopicSelect({ value, onChange, topics, loading, disabled }) {
  return (
    <select value={value} onChange={(e) => onChange(e.target.value)} disabled={disabled}>
      <option value="">🎲 Random topic</option>
      {topics.map((t) => (
        <option key={t.id} value={t.name}>{t.name} ({t.questionCount} question{t.questionCount > 1 ? "s" : ""})</option>
      ))}
      {value && !topics.some((t) => t.name === value) && !loading && <option value={value} disabled>{value} (no questions)</option>}
    </select>
  );
}

export default function Battles() {
  const sections = useApi(() => api.getSections());
  const [sectionId, setSectionId] = useState(""); // "" = all sections
  const [message, setMessage] = useState({ type: "", text: "" });
  const [busy, setBusy] = useState(false);

  // generate dialog
  const [asking, setAsking] = useState(false);
  const [name, setName] = useState("");
  const [time, setTime] = useState("15:00");
  const [topic, setTopic] = useState(""); // "" = random
  const [days, setDays] = useState([]); // days the battles repeat on

  // edit / delete a named battle
  const [editing, setEditing] = useState(null); // { set, name, time, topic }
  const [confirm, setConfirm] = useState(null); // the set to delete
  const [confirmFinalize, setConfirmFinalize] = useState(null); // the repeating battle to finalize
  const [openIds, setOpenIds] = useState(null); // expanded battles (null = default: today's)
  const [setPage, setSetPage] = useState(1);

  const sets = useApi(() => api.getBattleSets({ sectionId, limit: 100 }), [sectionId]);
  const log = useApi(() => api.getBattleLog({ sectionId }), [sectionId]);
  const series = useApi(() => api.getBattleSeries({ sectionId }), [sectionId]);

  const section = (sections.data || []).find((s) => String(s.id) === sectionId);
  // topics for the section being generated or edited
  const topicSection = editing ? String(editing.set.sectionId) : sectionId;
  const topics = useApi(() => (topicSection ? api.listTopics(topicSection) : Promise.resolve([])), [topicSection]);
  const playableTopics = (topics.data || []).filter((t) => t.questionCount > 0);

  const today = localToday();
  const setList = sets.data || [];
  const todaysSets = setList.filter((s) => s.date === today && (!sectionId || String(s.sectionId) === sectionId));
  const pages = Math.max(1, Math.ceil(setList.length / SETS_PER_PAGE));
  const page = Math.min(setPage, pages);
  const pageSets = setList.slice((page - 1) * SETS_PER_PAGE, page * SETS_PER_PAGE);
  const isOpen = (s) => (openIds ? openIds.includes(s.id) : s.date === today);

  const logRows = log.data || [];
  const logSort = useSort(logRows, null, "asc", { score: (b) => b.player1Score + b.player2Score });

  function reloadAll() {
    sets.reload();
    log.reload();
    series.reload();
    sections.reload();
  }

  // ---------- pause / resume / finalize a repeating battle ----------
  async function runSeries(ser, action) {
    setConfirmFinalize(null);
    try {
      const saved = await api.seriesAction(ser.id, action);
      const text = {
        pause: `"${saved.name}" is paused — no new battles are created and students can't play its matches until you resume it.`,
        resume: `"${saved.name}" resumed. Next battle: ${prettyDate(saved.nextDate, today)}.`,
        finalize: `"${saved.name}" is finalized — it won't repeat again. Matches already created can still be finished.`,
      }[action];
      setMessage({ type: "success", text });
      reloadAll();
    } catch (err) {
      setMessage({ type: "error", text: err.message });
    }
  }

  function seriesMenu(ser) {
    if (!ser) return [];
    const items = [];
    if (ser.status === "active") items.push({ label: "Pause", onClick: () => runSeries(ser, "pause") });
    if (ser.status === "paused") items.push({ label: "Resume", onClick: () => runSeries(ser, "resume") });
    if (ser.status !== "finalized") items.push({ label: "Finalize (stop repeating)", onClick: () => setConfirmFinalize(ser) });
    return items;
  }

  function toggle(s) {
    const current = openIds ?? setList.filter((x) => x.date === today).map((x) => x.id);
    setOpenIds(current.includes(s.id) ? current.filter((id) => id !== s.id) : [...current, s.id]);
  }

  // ---------- generate ----------
  function askGenerate() {
    setName("");
    setTime(section?.battleTime || "15:00");
    setTopic(section?.battleTopic || "");
    setDays(section?.battleDays || []);
    setMessage({ type: "", text: "" });
    setAsking(true);
  }

  async function handleGenerate(e) {
    e.preventDefault();
    setBusy(true);
    try {
      const res = await api.generateBattles({ sectionId, name, battleTime: time, topic, battleDays: days });
      setAsking(false);
      const repeat = days.length ? ` ${describeDays(days)}.` : "";
      setMessage({
        type: "success",
        text: `Created "${res.name}": ${res.created} match${res.created === 1 ? "" : "es"} at ${formatTime(time)}, topic ${res.topic}.${repeat}`,
      });
      setOpenIds((ids) => (ids ? [...ids, res.setId] : ids));
      setSetPage(1);
      reloadAll();
    } catch (err) {
      setAsking(false);
      setMessage({ type: "error", text: err.message });
    } finally {
      setBusy(false);
    }
  }

  // ---------- edit ----------
  function openEdit(s) {
    setMessage({ type: "", text: "" });
    setEditing({
      set: s,
      name: s.name,
      time: s.battleTime,
      topic: s.series ? s.series.topic || "" : s.randomTopic ? "" : s.topic,
      days: s.series && s.series.status !== "finalized" ? s.series.repeatDays : [],
    });
  }

  async function handleEdit(e) {
    e.preventDefault();
    const s = editing.set;
    const body = { name: editing.name, battleTime: editing.time };
    const currentTopic = s.series ? s.series.topic || "" : s.randomTopic ? "" : s.topic;
    const topicChanged = editing.topic !== currentTopic;
    if (topicChanged && (!s.started || s.series)) body.topic = editing.topic;
    const finalized = s.series?.status === "finalized";
    const oldDays = s.series && !finalized ? s.series.repeatDays : [];
    const daysChanged = !finalized && editing.days.join() !== oldDays.join();
    if (daysChanged) body.repeatDays = editing.days;
    setBusy(true);
    try {
      const saved = await api.updateBattleSet(s.id, body);
      setEditing(null);
      let text = `Saved "${saved.name}".`;
      if (topicChanged && !s.started) text += ` New topic: ${saved.topic} — every match got new questions.`;
      else if (topicChanged) text += " The new topic applies to the battles it creates from now on.";
      if (daysChanged) {
        text += editing.days.length
          ? ` ${describeDays(editing.days)}${saved.series?.nextDate ? ` — next battle ${prettyDate(saved.series.nextDate, today)}` : ""}.`
          : " It no longer repeats (finalized).";
      }
      setMessage({ type: "success", text });
      reloadAll();
    } catch (err) {
      setMessage({ type: "error", text: err.message });
      setEditing(null);
    } finally {
      setBusy(false);
    }
  }

  // ---------- delete ----------
  async function handleDelete() {
    const s = confirm;
    setConfirm(null);
    try {
      await api.deleteBattleSet(s.id);
      setMessage({
        type: "success",
        text: `Deleted "${s.name}".` + (s.completed ? " Points from its finished matches were given back." : ""),
      });
      reloadAll();
    } catch (err) {
      setMessage({ type: "error", text: err.message });
    }
  }

  return (
    <div className="page">
      <div className="toolbar">
        <SectionPicker allowAll sections={sections.data || []} value={sectionId} onChange={(id) => { setSectionId(id); setSetPage(1); setOpenIds(null); }} />
        <button className="btn coral" onClick={askGenerate} disabled={!sectionId}>
          ⚔️ Generate Battle
        </button>
        {!sectionId && <span className="muted">Pick a section to generate a battle.</span>}
      </div>
      <Notice message={message} onClose={() => setMessage({ type: "", text: "" })} />

      <Card title="Battles">
        <StateMessage loading={sets.loading && !sets.data} error={sets.error} />
        {sets.data && setList.length === 0 && (
          <EmptyState icon="⚔️" title="No battles yet">Pick a section and click "Generate Battle" to pair your students.</EmptyState>
        )}
        <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
          {pageSets.map((s) => {
            const open = isOpen(s);
            return (
              <div key={s.id} className={"topic-item" + (open ? " open" : "")}>
                <div className="topic-row" onClick={() => toggle(s)} style={{ flexWrap: "wrap" }}>
                  <span className="t-arrow">{open ? "▾" : "▸"}</span>
                  <span className="t-name">
                    {s.name}
                    <span className="muted" style={{ fontWeight: 500, fontSize: 12.5, display: "block" }}>
                      {s.date === today ? "Today" : s.date} · 🕒 {formatTime(s.battleTime)} · {s.randomTopic ? "🎲 " : ""}{s.topic}
                      {!sectionId && ` · 🏫 ${s.sectionName}`}
                    </span>
                  </span>
                  {s.auto && <Pill tone="purple">Auto-created</Pill>}
                  <SeriesPill series={s.series} />
                  <Pill tone={s.completed === s.matches ? "green" : s.started ? "gold" : ""}>
                    {s.completed}/{s.matches} finished
                  </Pill>
                  <KebabMenu
                    items={[
                      { label: "Edit", onClick: () => openEdit(s) },
                      ...seriesMenu(s.series),
                      { label: "Delete", danger: true, onClick: () => setConfirm(s) },
                    ]}
                  />
                </div>
                {open && (
                  <div className="topic-body">
                    {s.series && (
                      <div className="muted" style={{ fontSize: 13 }}>
                        {s.series.status === "finalized"
                          ? "🏁 Finalized — this battle no longer repeats."
                          : `${describeDays(s.series.repeatDays)} at ${formatTime(s.series.battleTime)}` +
                            (s.series.status === "paused"
                              ? " · ⏸ Paused: no new battles, and students can't play these matches until you resume."
                              : ` · next battle ${prettyDate(s.series.nextDate, today)}`)}
                      </div>
                    )}
                    <div className="table-wrap">
                      <table>
                        <thead>
                          <tr><th>Player 1</th><th>Player 2</th><th>Score</th><th>Status</th></tr>
                        </thead>
                        <tbody>
                          {s.battles.map((b) => (
                            <tr key={b.id}>
                              <td><Person name={b.player1} /></td>
                              <td><Person name={b.player2} /></td>
                              <td>{b.status === "pending" ? "—" : <strong>{b.player1Score} – {b.player2Score}</strong>}</td>
                              <td>
                                {b.winner && b.winner !== "Draw"
                                  ? <Pill tone="gold">🏆 {b.winner}</Pill>
                                  : <Pill tone={statusTone(b.statusLabel)}>{b.winner === "Draw" ? "Draw" : b.statusLabel}</Pill>}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
        <Pager page={page} pages={pages} onChange={setSetPage} />
      </Card>

      {series.data && series.data.length > 0 && (
        <Card title="Repeating Battles">
          <div className="table-wrap">
            <table>
              <thead>
                <tr><th>Battle</th><th>Repeats</th><th>Topic</th><th>Status</th><th>Next battle</th><th></th></tr>
              </thead>
              <tbody>
                {series.data.map((ser) => (
                  <tr key={ser.id}>
                    <td>
                      <strong>{ser.name}</strong>
                      {!sectionId && <div className="muted" style={{ fontSize: 12 }}>🏫 {ser.sectionName}</div>}
                    </td>
                    <td>{describeDays(ser.repeatDays).replace("Repeats ", "")} · {formatTime(ser.battleTime)}</td>
                    <td>{ser.topic || "🎲 Random"}</td>
                    <td><SeriesPill series={ser} /></td>
                    <td>{ser.status === "active" ? prettyDate(ser.nextDate, today) : "—"}</td>
                    <td style={{ whiteSpace: "nowrap" }}>
                      {ser.status === "active" && <button className="btn small" onClick={() => runSeries(ser, "pause")}>⏸ Pause</button>}
                      {ser.status === "paused" && <button className="btn small solid" onClick={() => runSeries(ser, "resume")}>▶ Resume</button>}
                      {ser.status !== "finalized" && (
                        <button className="btn small" style={{ marginLeft: 6 }} onClick={() => setConfirmFinalize(ser)}>🏁 Finalize</button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Card>
      )}

      <Card title="Battle Results Log">
        <StateMessage loading={log.loading} error={log.error} />
        {log.data && log.data.length === 0 && <EmptyState icon="🏁" title="No finished matches yet">Results appear here once students complete their duels.</EmptyState>}
        {log.data && log.data.length > 0 && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <SortTh label="Date" k="date" {...logSort} />
                  <SortTh label="Battle" k="setName" {...logSort} />
                  <SortTh label="Topic" k="topic" {...logSort} />
                  <SortTh label="Player 1" k="player1" {...logSort} />
                  <SortTh label="Player 2" k="player2" {...logSort} />
                  <SortTh label="Score" k="score" {...logSort} />
                  <SortTh label="Winner" k="winner" {...logSort} />
                </tr>
              </thead>
              <tbody>
                {logSort.sorted.map((b) => (
                  <tr key={b.id}>
                    <td>{b.date}</td>
                    <td>{b.setName || "—"}</td>
                    <td>{b.topic}</td>
                    <td><Person name={b.player1} /></td>
                    <td><Person name={b.player2} /></td>
                    <td><strong>{b.player1Score} – {b.player2Score}</strong></td>
                    <td>{b.winner && b.winner !== "Draw" ? <Pill tone="gold">🏆 {b.winner}</Pill> : <Pill>{b.winner || "—"}</Pill>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {asking && (
        <Modal title={`Generate a battle${section ? ` — ${section.name}` : ""}`} onClose={() => setAsking(false)} width={440}>
          <form onSubmit={handleGenerate}>
            {todaysSets.length > 0 && (
              <div className="notice" style={{ marginBottom: 12 }}>
                Today already has {todaysSets.length} battle{todaysSets.length > 1 ? "s" : ""}. This adds a new one — the others stay.
              </div>
            )}
            <div className="field">
              <label>Battle name</label>
              <input type="text" value={name} maxLength={120} onChange={(e) => setName(e.target.value)}
                placeholder={`e.g. Monday Review (blank = "Battle ${todaysSets.length + 1}")`} autoFocus />
            </div>
            <div className="field">
              <label>Battle time</label>
              <input type="time" value={time} onChange={(e) => setTime(e.target.value)} required />
            </div>
            <div className="field">
              <label>Topic</label>
              <TopicSelect value={topic} onChange={setTopic} topics={playableTopics} loading={topics.loading} />
              <div className="hint">{topic ? "Every match uses questions from this topic." : "A topic is picked at random each time."}</div>
              {topics.error && <div className="hint">Couldn't load topics: {topics.error}</div>}
            </div>
            <div className="field">
              <label>Repeat on</label>
              <DayPicker value={days} onChange={setDays} />
              <div className="hint">
                {days.length
                  ? `${describeDays(days)} — a battle with this name, time and topic is created automatically on these days.`
                  : "Pick days to create this battle automatically every week. Leave all off for a one-time battle."}
              </div>
            </div>
            <div className="actions">
              <button type="button" className="btn" onClick={() => setAsking(false)}>Cancel</button>
              <button type="submit" className="btn solid" disabled={busy || !time}>
                {busy ? "Generating..." : "Generate Battle"}
              </button>
            </div>
          </form>
        </Modal>
      )}

      {editing && (
        <Modal title={`Edit battle — ${editing.set.name}`} onClose={() => setEditing(null)} width={440}>
          <form onSubmit={handleEdit}>
            <div className="field">
              <label>Battle name</label>
              <input type="text" value={editing.name} maxLength={120} required autoFocus
                onChange={(e) => setEditing({ ...editing, name: e.target.value })} />
            </div>
            <div className="field">
              <label>Battle time</label>
              <input type="time" value={editing.time} required onChange={(e) => setEditing({ ...editing, time: e.target.value })} />
            </div>
            <div className="field">
              <label>Topic</label>
              <TopicSelect value={editing.topic} onChange={(t) => setEditing({ ...editing, topic: t })}
                topics={playableTopics} loading={topics.loading} disabled={editing.set.started && !editing.set.series} />
              <div className="hint">
                {editing.set.started
                  ? "Students have already started playing, so this battle keeps its questions."
                  : "Changing the topic gives every match new questions."}
                {editing.set.series && " It's also used for the battles this creates from now on."}
              </div>
            </div>
            <div className="field">
              <label>Repeat on</label>
              {editing.set.series?.status === "finalized" ? (
                <div className="hint">🏁 This battle was finalized, so it no longer repeats.</div>
              ) : (
                <>
                  <DayPicker value={editing.days} onChange={(d) => setEditing({ ...editing, days: d })} />
                  <div className="hint">
                    {editing.days.length
                      ? `${describeDays(editing.days)} — a new "${editing.name || editing.set.name}" battle is created on these days.`
                      : editing.set.series
                        ? "No days picked: saving stops the repeat for good (finalizes it)."
                        : "Pick days to make this battle repeat every week."}
                  </div>
                </>
              )}
            </div>
            <div className="actions">
              <button type="button" className="btn" onClick={() => setEditing(null)}>Cancel</button>
              <button type="submit" className="btn solid" disabled={busy}>{busy ? "Saving..." : "Save"}</button>
            </div>
          </form>
        </Modal>
      )}

      {confirmFinalize && (
        <ConfirmDialog title="Finalize repeating battle?" confirmLabel="Finalize" onConfirm={() => runSeries(confirmFinalize, "finalize")}
          onCancel={() => setConfirmFinalize(null)}>
          "{confirmFinalize.name}" will stop repeating for good — no new battles will be created. Matches already created can
          still be finished. To stop it only for a while, use Pause instead.
        </ConfirmDialog>
      )}

      {confirm && (
        <ConfirmDialog title="Delete battle?" confirmLabel="Delete" onConfirm={handleDelete} onCancel={() => setConfirm(null)}>
          "{confirm.name}" and its {confirm.matches} match{confirm.matches === 1 ? "" : "es"} will be permanently deleted.
          {confirm.completed > 0 &&
            ` ${confirm.completed} match${confirm.completed === 1 ? " is" : "es are"} already finished — the points won and lost in them will be given back.`}
          {confirm.series && confirm.series.status !== "finalized" &&
            " Its repeating schedule keeps creating new battles — use Finalize to stop it."}
        </ConfirmDialog>
      )}
    </div>
  );
}
