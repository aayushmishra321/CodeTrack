"use client";
import { Bar, BarChart, Cell, LabelList, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";

const tip = { contentStyle: { background: "var(--card)", border: "1px solid var(--border)", borderRadius: 8, fontSize: 12, color: "var(--foreground)" }, itemStyle: { color: "var(--foreground)" } };

export function DifficultyDonut({ easy, medium, hard }: { easy: number; medium: number; hard: number }) {
  const data = [{ name: "Easy", value: easy, c: "var(--easy)" }, { name: "Medium", value: medium, c: "var(--medium)" }, { name: "Hard", value: hard, c: "var(--hard)" }];
  const total = easy + medium + hard;
  return (
    <div className="flex items-center gap-4">
      <div className="relative size-36 shrink-0" role="img" aria-label={`Solved by difficulty: ${easy} easy, ${medium} medium, ${hard} hard`}>
        <ResponsiveContainer>
          <PieChart>
            <Pie data={total ? data : [{ name: "none", value: 1, c: "var(--muted)" }]} dataKey="value" innerRadius={46} outerRadius={64} paddingAngle={total ? 2 : 0} stroke="none" isAnimationActive={false}>
              {(total ? data : [{ c: "var(--muted)" }]).map((d, i) => <Cell key={i} fill={d.c} />)}
            </Pie>
            {total > 0 && <Tooltip {...tip} />}
          </PieChart>
        </ResponsiveContainer>
        <div className="pointer-events-none absolute inset-0 grid place-items-center text-center"><div><div className="tnum text-2xl font-semibold">{total}</div><div className="text-xs text-muted-foreground">solved</div></div></div>
      </div>
      <ul className="space-y-1.5 text-sm">
        {data.map((d) => <li key={d.name} className="flex items-center gap-2"><span className="size-2.5 rounded-sm" style={{ background: d.c }} aria-hidden /><span className="w-14 text-muted-foreground">{d.name}</span><span className="tnum font-medium">{d.value}</span></li>)}
      </ul>
    </div>
  );
}

export function WeeklyBars({ days }: { days: { date: string; solved: number; active: number }[] }) {
  const data = days.map((d) => ({ day: new Date(d.date + "T12:00:00").toLocaleDateString(undefined, { weekday: "short" }), Solved: d.solved, Activity: d.active }));
  return (
    <div className="h-40" role="img" aria-label={`Activity over the last 7 days: ${days.map((d) => `${d.date} ${d.active}`).join(", ")}`}>
      <ResponsiveContainer>
        <BarChart data={data} margin={{ top: 4, right: 0, left: -24, bottom: 0 }}>
          <XAxis dataKey="day" tickLine={false} axisLine={false} fontSize={12} stroke="var(--muted-foreground)" />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false} fontSize={12} stroke="var(--muted-foreground)" />
          <Tooltip {...tip} cursor={{ fill: "var(--muted)" }} />
          <Bar dataKey="Activity" fill="var(--accent)" radius={[3, 3, 0, 0]} isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}

export function HBars({ data, label }: { data: { name: string; value: number }[]; label: string }) {
  return (
    <div style={{ height: Math.max(120, data.length * 28) }} role="img" aria-label={`${label}: ${data.map((d) => `${d.name} ${d.value}`).join(", ")}`}>
      <ResponsiveContainer>
        <BarChart data={data} layout="vertical" margin={{ top: 0, right: 32, left: 0, bottom: 0 }}>
          <XAxis type="number" hide />
          <YAxis type="category" dataKey="name" width={120} tickLine={false} axisLine={false} fontSize={12} stroke="var(--muted-foreground)" />
          <Tooltip {...tip} cursor={{ fill: "var(--muted)" }} />
          <Bar dataKey="value" fill="var(--accent)" radius={[0, 3, 3, 0]} barSize={14} isAnimationActive={false}><LabelList dataKey="value" position="right" fontSize={12} fill="var(--foreground)" /></Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}

/** GitHub-style year heatmap. Cells are days with recorded activity; everything else is empty. */
export function Heatmap({ days }: { days: { date: string; active: number }[] }) {
  const map = new Map(days.map((d) => [d.date, d.active]));
  const end = new Date(); end.setHours(12, 0, 0, 0);
  const start = new Date(end); start.setDate(start.getDate() - 364); start.setDate(start.getDate() - start.getDay());
  const weeks: { date: string; n: number }[][] = [];
  for (const d = new Date(start); d <= end; d.setDate(d.getDate() + 1)) {
    if (d.getDay() === 0) weeks.push([]);
    const key = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
    weeks[weeks.length - 1].push({ date: key, n: map.get(key) ?? 0 });
  }
  const level = (n: number) => (n === 0 ? "bg-muted" : n === 1 ? "bg-accent/30" : n <= 3 ? "bg-accent/55" : n <= 6 ? "bg-accent/80" : "bg-accent");
  const total = days.reduce((a, d) => a + d.active, 0);
  return (
    <div>
      <div className="overflow-x-auto pb-1">
        <div className="flex gap-[3px]" role="img" aria-label={`Activity heatmap for the past year: ${total} recorded actions on ${days.length} days`}>
          {weeks.map((w, i) => (
            <div key={i} className="flex flex-col gap-[3px]">
              {w.map((c) => <div key={c.date} title={`${c.n} ${c.n === 1 ? "action" : "actions"} on ${c.date}`} className={`size-[11px] rounded-[2px] ${level(c.n)}`} />)}
            </div>))}
        </div>
      </div>
      <div className="mt-2 flex items-center justify-end gap-1 text-xs text-muted-foreground">Less{[0, 1, 3, 6, 9].map((n) => <span key={n} className={`size-[11px] rounded-[2px] ${level(n)}`} aria-hidden />)}More</div>
    </div>
  );
}

/** Problems solved per week for the last 12 weeks (week starts Monday, in the user's time zone). */
export function WeeklyTrend({ weeks }: { weeks: { weekStart: string; solved: number }[] }) {
  const data = weeks.map((w) => ({ week: new Date(w.weekStart + "T12:00:00").toLocaleDateString(undefined, { month: "short", day: "numeric" }), Solved: w.solved }));
  return (
    <div className="h-48" role="img" aria-label={`Problems solved per week, last 12 weeks: ${weeks.map((w) => `week of ${w.weekStart}: ${w.solved}`).join(", ")}`}>
      <ResponsiveContainer>
        <BarChart data={data} margin={{ top: 4, right: 0, left: -24, bottom: 0 }}>
          <XAxis dataKey="week" tickLine={false} axisLine={false} fontSize={11} stroke="var(--muted-foreground)" interval={1} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false} fontSize={12} stroke="var(--muted-foreground)" />
          <Tooltip {...tip} cursor={{ fill: "var(--muted)" }} />
          <Bar dataKey="Solved" fill="var(--accent)" radius={[3, 3, 0, 0]} isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}
