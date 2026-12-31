"use client";
import { BookOpen, CheckCircle2, Layers, Loader2, RotateCcw, Trophy } from "lucide-react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { MiniMarkdown } from "@/components/app/mini-markdown";
import { Button } from "@/components/ui/button";
import { Card, CardBody } from "@/components/ui/card";
import { Field, Select } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/components/ui/states";
import { NOTE_HREF } from "@/lib/library-ask";
import { days, nextInterval, planSession, useCardBank, useCardIndex, useQuizReset, useQuizReview, useQuizState, type Outcome, type Progress, type QuizCard } from "@/lib/library-quiz";
import { cn } from "@/lib/utils";

const ANSWERS: { outcome: Outcome; label: string; key: string; hint: string; tone: string }[] = [
  { outcome: "AGAIN", label: "Again", key: "1", hint: "I did not know it", tone: "border-hard/50 hover:bg-hard-soft" },
  { outcome: "HARD", label: "Hard", key: "2", hint: "I recalled it with effort", tone: "border-medium/50 hover:bg-medium-soft" },
  { outcome: "GOOD", label: "Good", key: "3", hint: "I knew it", tone: "border-easy/50 hover:bg-easy-soft" },
  { outcome: "EASY", label: "Easy", key: "4", hint: "Too easy", tone: "border-accent/50 hover:bg-accent-soft" },
];
type Queued = { card: QuizCard; retry: boolean };

/** Spaced-repetition quiz over the Study Library's interview questions. Self-assessed: you read the model answer and say how well you knew it. */
export function LibraryQuiz() {
  const sp = useSearchParams();
  const router = useRouter();
  const index = useCardIndex();
  const state = useQuizState();
  const note = sp.get("note") && NOTE_HREF.test(sp.get("note")!) ? sp.get("note")! : null;
  const noteSubject = note?.split("/")[2];
  const [subject, setSubject] = useState<string>(noteSubject ?? "all");
  const subjects = useMemo(() => (subject === "all" ? (index.data?.subjects.map((s) => s.slug) ?? []) : [subject]), [subject, index.data]);
  const bank = useCardBank(subjects);
  const [session, setSession] = useState<Queued[] | null>(null);
  const [done, setDone] = useState({ reviewed: 0, again: 0 });

  const progress = useMemo<Progress[]>(() => state.data?.cards ?? [], [state.data]);
  const plan = useMemo(() => (bank.data ? planSession(bank.data, progress, { note: note ?? undefined }) : null), [bank.data, progress, note]);

  const start = () => { if (!plan) return; setDone({ reviewed: 0, again: 0 }); setSession([...plan.due, ...plan.fresh].map((card) => ({ card, retry: false }))); };

  if (index.isLoading || state.isLoading) return <Skeleton className="h-64" />;
  if (index.isError || state.isError) return <ErrorState error={index.error ?? state.error} retry={() => { void index.refetch(); void state.refetch(); }} />;
  const sum = state.data!.summary;

  if (session) return <Session queue={session} setQueue={setSession} progress={progress} done={done} setDone={setDone} onExit={() => setSession(null)} />;

  const total = plan ? plan.due.length + plan.fresh.length : 0;
  return (
    <div className="mx-auto max-w-3xl space-y-4">
      <ul className="grid grid-cols-2 gap-3 sm:grid-cols-4" aria-label="Your quiz progress">
        {[["Due now", sum.dueNow], ["Learned", sum.learned], ["Due in 7 days", sum.dueNext7Days], ["Reviewed today", sum.reviewedToday]].map(([l, v]) => (
          <li key={l as string} className="rounded-xl border bg-card p-3"><div className="tnum text-2xl font-semibold">{v}</div><div className="text-xs text-muted-foreground">{l}</div></li>))}
      </ul>
      <Card><CardBody className="space-y-4 pt-4">
        <p className="flex items-center gap-2 text-sm font-medium"><Layers className="size-4 text-accent" aria-hidden />{index.data!.total} interview questions from the library notes, with spaced repetition.</p>
        <p className="text-sm text-muted-foreground">Read the question, recall your answer, then reveal the model answer and rate yourself. Questions you miss come back tomorrow; ones you know come back after longer and longer gaps.</p>
        {note ? (
          <p className="inline-flex items-center gap-2 rounded-full border bg-accent-soft px-3 py-1 text-xs">Only this note: <span className="font-medium">{sp.get("title")?.slice(0, 80) || note.split("/").pop()!.replace(/-/g, " ")}</span>
            <button type="button" className="underline" onClick={() => router.replace("/library/quiz")}>All notes</button></p>
        ) : (
          <Field label="Subject" htmlFor="quiz-subject"><Select id="quiz-subject" className="max-w-xs" value={subject} onChange={(e) => setSubject(e.target.value)}>
            <option value="all">All subjects ({index.data!.total})</option>
            {index.data!.subjects.map((s) => <option key={s.slug} value={s.slug}>{s.title} ({s.cards})</option>)}
          </Select></Field>)}
        {bank.isLoading && <Skeleton className="h-10" />}
        {bank.isError && <ErrorState error={bank.error} retry={() => void bank.refetch()} />}
        {plan && (
          <div className="space-y-3">
            <p className="text-sm" role="status">
              {total === 0 ? (note && !bank.data?.some((c) => c.href === note) ? "This note has no interview questions yet." : plan.freshTotal === 0 && plan.dueTotal === 0 ? "Nothing due here. You are all caught up; come back when cards are due." : "Nothing to review right now.")
                : <><strong>{plan.due.length}</strong> due and <strong>{plan.fresh.length}</strong> new {plan.fresh.length === 1 ? "question" : "questions"} in this session{plan.freshTotal > plan.fresh.length && <span className="text-muted-foreground"> ({plan.freshTotal - plan.fresh.length} more new ones wait for the next session)</span>}.</>}
            </p>
            <Button className="btn-3d" disabled={total === 0} onClick={start}>Start session</Button>
          </div>)}
      </CardBody></Card>
      {sum.learned > 0 && <ResetButton />}
    </div>
  );
}

function ResetButton() {
  const reset = useQuizReset();
  return <div className="text-right"><button type="button" disabled={reset.isPending} onClick={() => { if (window.confirm("Forget all your quiz progress? Every question becomes new again.")) reset.mutate(); }}
    className="inline-flex items-center gap-1.5 text-xs text-muted-foreground underline underline-offset-2 hover:text-foreground"><RotateCcw className="size-3" aria-hidden />Reset quiz progress</button></div>;
}

function Session({ queue, setQueue, progress, done, setDone, onExit }: {
  queue: Queued[]; setQueue: (q: Queued[] | null) => void; progress: Progress[]; done: { reviewed: number; again: number }; setDone: (d: { reviewed: number; again: number }) => void; onExit: () => void;
}) {
  const review = useQuizReview();
  const [shown, setShown] = useState(false);
  const [total] = useState(queue.length);
  const heading = useRef<HTMLHeadingElement>(null);
  const current = queue[0];
  const known = current ? progress.find((p) => p.id === current.card.id)?.intervalDays : undefined;

  const answer = useCallback((o: Outcome) => {
    if (!current || review.isPending) return;
    const next = (): void => {
      const rest = queue.slice(1);
      setDone({ reviewed: done.reviewed + (current.retry ? 0 : 1), again: done.again + (o === "AGAIN" && !current.retry ? 1 : 0) });
      setQueue(o === "AGAIN" ? [...rest, { card: current.card, retry: true }] : rest);   // a missed card comes round again in this session
      setShown(false);
    };
    if (current.retry) { next(); return; }                                                   // the schedule was already saved when it was first missed
    review.mutate({ cardId: current.card.id, href: current.card.href, outcome: o }, { onSuccess: next });
  }, [current, review, queue, done, setDone, setQueue]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.ctrlKey || e.metaKey || e.altKey || (e.target as HTMLElement).closest("input,select,textarea,button,a")) return;
      if (!shown && (e.key === " " || e.key === "Enter")) { e.preventDefault(); setShown(true); }
      else if (shown && ["1", "2", "3", "4"].includes(e.key)) answer(ANSWERS[Number(e.key) - 1].outcome);
    };
    window.addEventListener("keydown", onKey); return () => window.removeEventListener("keydown", onKey);
  }, [shown, answer]);
  useEffect(() => { heading.current?.focus(); }, [current?.card.id, current?.retry]);

  if (!current) return (
    <div className="mx-auto max-w-xl">
      <Card><CardBody className="space-y-3 pt-6 text-center">
        <Trophy className="mx-auto size-8 text-accent" aria-hidden />
        <h2 className="text-lg font-semibold">Session complete</h2>
        <p className="text-sm text-muted-foreground" role="status">You reviewed {done.reviewed} {done.reviewed === 1 ? "question" : "questions"}{done.again > 0 ? `, and ${done.again} will come back tomorrow.` : ". Nicely done."}</p>
        <Button className="btn-3d" onClick={onExit}>Back to the quiz</Button>
      </CardBody></Card></div>);

  const position = Math.min(done.reviewed + 1, total);
  return (
    <div className="mx-auto max-w-3xl space-y-3">
      <div className="flex items-center justify-between gap-2 text-xs text-muted-foreground">
        <span className="tnum" aria-live="polite">Question {position} of {total}{current.retry && " · second try"}</span>
        <button type="button" onClick={() => setQueue(null)} className="underline underline-offset-2 hover:text-foreground">End session</button>
      </div>
      <div className="h-1.5 overflow-hidden rounded-full bg-muted" role="progressbar" aria-label="Session progress" aria-valuemin={0} aria-valuemax={total} aria-valuenow={done.reviewed}><div className="h-full bg-accent transition-all" style={{ width: `${(done.reviewed / total) * 100}%` }} /></div>
      <Card><CardBody className="space-y-4 pt-4">
        <Link href={current.card.href} className="inline-flex items-center gap-1.5 text-xs text-accent underline underline-offset-2"><BookOpen className="size-3" aria-hidden />{current.card.noteTitle}</Link>
        <h2 ref={heading} tabIndex={-1} className="text-lg font-semibold leading-snug outline-none">{current.card.q}</h2>
        {!shown ? (
          <Button className="btn-3d" onClick={() => setShown(true)}>Show answer <kbd className="ml-2 rounded border px-1 text-[10px] font-normal opacity-70">Space</kbd></Button>
        ) : (
          <>
            <div className="rounded-lg border bg-muted/30 p-3"><MiniMarkdown text={current.card.a} /></div>
            <div>
              <p className="mb-2 text-sm font-medium" id="rate-label">How well did you know it?</p>
              <div role="group" aria-labelledby="rate-label" className="grid grid-cols-2 gap-2 sm:grid-cols-4">
                {ANSWERS.map((a) => (
                  <button key={a.outcome} type="button" disabled={review.isPending} onClick={() => answer(a.outcome)} className={cn("flex flex-col items-start gap-0.5 rounded-xl border bg-card px-3 py-2 text-left text-sm transition-colors disabled:opacity-60", a.tone)}>
                    <span className="flex items-center gap-1.5 font-medium">{review.isPending ? <Loader2 className="size-3.5 animate-spin" aria-hidden /> : <CheckCircle2 className="size-3.5 opacity-60" aria-hidden />}{a.label}<kbd className="rounded border px-1 text-[10px] font-normal opacity-70">{a.key}</kbd></span>
                    <span className="text-xs text-muted-foreground">{a.hint}</span>
                    <span className="tnum text-xs text-muted-foreground">{current.retry ? "again this session" : `back in ${days(nextInterval(known, a.outcome))}`}</span>
                  </button>))}
              </div>
            </div>
          </>)}
      </CardBody></Card>
    </div>
  );
}
