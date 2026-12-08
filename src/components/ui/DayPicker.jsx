// Days of the week a section's battles repeat on. value = ["MON", "WED", ...] ([] = no repeat).
export const DAYS = [
  { code: "MON", label: "Mon" },
  { code: "TUE", label: "Tue" },
  { code: "WED", label: "Wed" },
  { code: "THU", label: "Thu" },
  { code: "FRI", label: "Fri" },
  { code: "SAT", label: "Sat" },
  { code: "SUN", label: "Sun" },
];

const WEEKDAYS = ["MON", "TUE", "WED", "THU", "FRI"];

export function describeDays(days = []) {
  if (days.length === 0) return "Doesn't repeat";
  if (days.length === 7) return "Repeats every day";
  if (days.length === 5 && WEEKDAYS.every((d) => days.includes(d))) return "Repeats every weekday";
  return "Repeats every " + DAYS.filter((d) => days.includes(d.code)).map((d) => d.label).join(", ");
}

export default function DayPicker({ value = [], onChange }) {
  function toggle(code) {
    const next = value.includes(code) ? value.filter((d) => d !== code) : [...value, code];
    onChange(DAYS.map((d) => d.code).filter((d) => next.includes(d)));
  }

  return (
    <div>
      <div style={{ display: "flex", flexWrap: "wrap", gap: 6 }}>
        {DAYS.map((d) => (
          <button
            key={d.code}
            type="button"
            className={"chip" + (value.includes(d.code) ? " active" : "")}
            aria-pressed={value.includes(d.code)}
            onClick={() => toggle(d.code)}
          >
            {d.label}
          </button>
        ))}
      </div>
      <div style={{ display: "flex", flexWrap: "wrap", gap: 12, marginTop: 6 }}>
        <button type="button" className="linkbtn" onClick={() => onChange(WEEKDAYS)}>Weekdays</button>
        <button type="button" className="linkbtn" onClick={() => onChange(DAYS.map((d) => d.code))}>Every day</button>
        <button type="button" className="linkbtn" onClick={() => onChange([])}>None</button>
      </div>
    </div>
  );
}
