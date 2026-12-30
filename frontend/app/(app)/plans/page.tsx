"use client";
import { Plus } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Field, Input, Select } from "@/components/ui/input";
import { Meter, PageHeader } from "@/components/ui/misc";
import { MultiSelect } from "@/components/ui/multi-select";
import { Skeleton } from "@/components/ui/skeleton";
import { EmptyState, ErrorState } from "@/components/ui/states";
import { RequireAuth } from "@/lib/auth";
import { useAllCompanies, useTopics } from "@/lib/hooks";
import { useCreatePlan, usePlans } from "@/lib/study";
import { PERIODS } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";

function CreateForm({ onDone }: { onDone: () => void }) {
  const router = useRouter();
  const companies = useAllCompanies();
  const topics = useTopics();
  const create = useCreatePlan();
  const [f, setF] = useState({ name: "", companySlug: "", period: "ALL", dailyQuestions: 2, minutesPerDay: "", interviewDate: "", days: "", skillLevel: "" });
  const [topicSlugs, setTopicSlugs] = useState<string[]>([]);
  const [diffs, setDiffs] = useState<string[]>([]);
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => setF({ ...f, [k]: e.target.value });
  return (
    <Card className="mb-6"><CardHeader title="New study plan" description="Built from the imported company lists: problems you have not solved, ranked by relative frequency score, mixed for your skill level and ordered easy to hard." />
      <CardBody>
        <form className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3" onSubmit={(e) => {
          e.preventDefault();
          create.mutate({ name: f.name || undefined, companySlug: f.companySlug || undefined, period: f.period, dailyQuestions: Number(f.dailyQuestions), minutesPerDay: f.minutesPerDay ? Number(f.minutesPerDay) : undefined,
            interviewDate: f.interviewDate || undefined, days: f.days ? Number(f.days) : undefined, skillLevel: f.skillLevel || undefined, topicSlugs: topicSlugs.length ? topicSlugs : undefined, difficulties: diffs.length ? diffs : undefined },
            { onSuccess: (d) => { onDone(); router.push(`/plans/${d.plan.id}`); } });
        }}>
          <Field label="Plan name" htmlFor="pn" hint="Optional"><Input id="pn" value={f.name} onChange={set("name")} maxLength={160} /></Field>
          <Field label="Company" htmlFor="pc" hint="Leave empty to use all lists"><Select id="pc" className="w-full" value={f.companySlug} onChange={set("companySlug")}><option value="">All companies</option>{(companies.data ?? []).filter((c) => c.totalProblems > 0).map((c) => <option key={c.slug} value={c.slug}>{c.name}</option>)}</Select></Field>
          <Field label="Source time category" htmlFor="pp"><Select id="pp" className="w-full" value={f.period} onChange={set("period")}>{PERIODS.map((p) => <option key={p.id} value={p.id}>{p.label}</option>)}</Select></Field>
          <Field label="Problems per day" htmlFor="pd"><Input id="pd" type="number" min={1} max={20} value={f.dailyQuestions} onChange={set("dailyQuestions")} required /></Field>
          <Field label="Interview date" htmlFor="pi" hint="The plan ends here. Without it you get a 30-day plan."><Input id="pi" type="date" value={f.interviewDate} onChange={set("interviewDate")} /></Field>
          <Field label="Or number of days" htmlFor="pdays" hint="Ignored if an interview date is set"><Input id="pdays" type="number" min={1} max={365} value={f.days} onChange={set("days")} /></Field>
          <Field label="Minutes per day" htmlFor="pm" hint="Optional, for your own reference"><Input id="pm" type="number" min={10} max={720} value={f.minutesPerDay} onChange={set("minutesPerDay")} /></Field>
          <Field label="Skill level" htmlFor="ps" hint="Defaults to the level in your settings"><Select id="ps" className="w-full" value={f.skillLevel} onChange={set("skillLevel")}><option value="">From my settings</option><option value="BEGINNER">Beginner</option><option value="INTERMEDIATE">Intermediate</option><option value="ADVANCED">Advanced</option></Select></Field>
          <div className="space-y-1.5"><span className="text-sm font-medium">Limit to topics / difficulty</span>
            <div className="flex flex-wrap gap-2"><MultiSelect label="Topics" value={topicSlugs} onChange={setTopicSlugs} loading={topics.isLoading} options={(topics.data ?? []).map((t) => ({ value: t.slug, label: t.name, hint: String(t.totalProblems) }))} />
              <MultiSelect label="Difficulty" value={diffs} onChange={setDiffs} options={["EASY", "MEDIUM", "HARD"].map((d) => ({ value: d, label: d[0] + d.slice(1).toLowerCase() }))} /></div></div>
          <div className="flex items-end gap-2 sm:col-span-2 lg:col-span-3"><Button type="submit" variant="primary" disabled={create.isPending}>{create.isPending ? "Building…" : "Create plan"}</Button><Button type="button" variant="ghost" onClick={onDone}>Cancel</Button></div>
        </form>
      </CardBody></Card>
  );
}

function View() {
  const q = usePlans();
  const [open, setOpen] = useState(false);
  const plans = q.data ?? [];
  return (
    <>
      <PageHeader title="Study Plans" description="Schedules built from the company lists in your data. Tasks complete when you mark the problem solved anywhere in CodeTrack." actions={!open && <Button variant="primary" onClick={() => setOpen(true)}><Plus />New plan</Button>} />
      {open && <CreateForm onDone={() => setOpen(false)} />}
      {q.isLoading ? <Skeleton className="h-32" /> : q.error ? <ErrorState error={q.error} retry={() => q.refetch()} /> : plans.length === 0 ? (
        !open && <EmptyState title="No plans yet" action={<Button variant="primary" className="mt-2" onClick={() => setOpen(true)}>Create your first plan</Button>}>Pick a company, say how many problems a day you can do and when your interview is, and CodeTrack schedules unsolved problems from that company&apos;s list.</EmptyState>) : (
        <div className="grid gap-4 md:grid-cols-2">{plans.map((p) => (
          <Card key={p.id}><CardBody className="pt-5"><Link href={`/plans/${p.id}`} className="text-lg font-semibold hover:text-accent hover:underline">{p.name}</Link>
            <p className="mt-1 text-sm text-muted-foreground">{p.companyName ?? "All companies"} · {p.dailyQuestions ?? "?"}/day · {p.skillLevel.toLowerCase()}{p.interviewDate ? ` · until ${new Date(p.interviewDate + "T12:00:00").toLocaleDateString(undefined, { dateStyle: "medium" })}` : ""}</p>
            <Meter className="mt-3" value={p.stats.done} max={Math.max(p.stats.total, 1)} label={`${p.name} progress`} />
            <p className="tnum mt-2 text-sm">{p.stats.done} / {p.stats.total} done{p.stats.missed > 0 && <span className="ml-2 font-medium text-danger">{p.stats.missed} missed</span>}{p.stats.dueToday > 0 && <span className="ml-2 text-muted-foreground">{p.stats.dueToday} due today</span>}</p>
          </CardBody></Card>))}</div>)}
    </>
  );
}

export default function PlansPage() { usePageTitle("Study Plans"); return <RequireAuth><View /></RequireAuth>; }
