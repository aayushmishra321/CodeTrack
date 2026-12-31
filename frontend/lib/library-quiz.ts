"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "./api";

/** One flashcard: an interview question and its model answer (Markdown), taken from a Study Library note. */
export type QuizCard = { id: string; href: string; q: string; a: string; noteTitle: string; subject: string };
export type Outcome = "AGAIN" | "HARD" | "GOOD" | "EASY";
export type Progress = { id: string; href: string; dueAt: string; intervalDays: number; reviewCount: number; lapses: number; due: boolean };
export type QuizSummary = { learned: number; dueNow: number; dueNext7Days: number; reviewedToday: number };
export type QuizState = { cards: Progress[]; summary: QuizSummary };
export type CardIndex = { subjects: { slug: string; title: string; cards: number }[]; total: number };
type BankFile = { notes: Record<string, string>; cards: [string, string, string, string][] };

const fileOf = (slug: string) => `/library-cards/${slug}.json`;

export function useCardIndex() {
  return useQuery({ queryKey: ["library-cards-index"], staleTime: Infinity, queryFn: async (): Promise<CardIndex> => { const r = await fetch("/library-cards/index.json"); if (!r.ok) throw new Error("Could not load the question bank"); return r.json(); } });
}

/** The cards of the chosen subjects (static files, cached for the session). */
export function useCardBank(subjects: string[]) {
  return useQuery({
    queryKey: ["library-cards", [...subjects].sort().join(",")], enabled: subjects.length > 0, staleTime: Infinity,
    queryFn: async (): Promise<QuizCard[]> => {
      const files = await Promise.all(subjects.map(async (s) => { const r = await fetch(fileOf(s)); if (!r.ok) throw new Error("Could not load the question bank"); return [s, (await r.json()) as BankFile] as const; }));
      return files.flatMap(([subject, f]) => f.cards.map(([id, href, q, a]) => ({ id, href, q, a, noteTitle: f.notes[href] ?? href, subject })));
    },
  });
}

export function useQuizState() { return useQuery({ queryKey: ["library-quiz"], queryFn: () => api<QuizState>("/library/quiz"), staleTime: 10_000 }); }

export function useQuizReview() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: { cardId: string; href: string; outcome: Outcome }) => api<QuizState>("/library/quiz/review", { method: "POST", body: b }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["library-quiz"] }),
    onError: (e) => toast.error(e instanceof Error ? e.message : "Could not save your answer"),
  });
}

export function useQuizReset() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: () => api<void>("/library/quiz", { method: "DELETE" }), onSuccess: () => qc.invalidateQueries({ queryKey: ["library-quiz"] }),
    onError: (e) => toast.error(e instanceof Error ? e.message : "Could not reset the quiz") });
}

export type SessionPlan = { due: QuizCard[]; fresh: QuizCard[]; dueTotal: number; freshTotal: number };

/**
 * What a session contains: cards that are due (most overdue first), then new cards up to `newLimit`. Cards the learner has already
 * started but that are not due yet are left alone. New cards are interleaved across notes (round-robin) so a session is not one long topic.
 */
export function planSession(cards: QuizCard[], progress: Progress[], opts: { note?: string; maxDue?: number; newLimit?: number } = {}): SessionPlan {
  const { note, maxDue = 30, newLimit = 10 } = opts;
  const scoped = note ? cards.filter((c) => c.href === note) : cards;
  const byId = new Map(progress.map((p) => [p.id, p]));
  const dueAll = scoped.filter((c) => byId.get(c.id)?.due).sort((a, b) => Date.parse(byId.get(a.id)!.dueAt) - Date.parse(byId.get(b.id)!.dueAt));
  const freshAll = scoped.filter((c) => !byId.has(c.id));
  const perNote = new Map<string, QuizCard[]>();
  for (const c of freshAll) perNote.set(c.href, [...(perNote.get(c.href) ?? []), c]);
  const rounds: QuizCard[] = []; const lists = [...perNote.values()];
  for (let i = 0; rounds.length < freshAll.length; i++) for (const l of lists) if (l[i]) rounds.push(l[i]);
  return { due: dueAll.slice(0, maxDue), fresh: rounds.slice(0, newLimit), dueTotal: dueAll.length, freshTotal: freshAll.length };
}

/** How long until the next review for each answer, shown on the buttons so the choice is concrete. */
export function nextInterval(current: number | undefined, o: Outcome): number {
  const cur = Math.max(current ?? 1, 1);
  const n = o === "AGAIN" ? 1 : o === "HARD" ? Math.max(1, Math.round(cur * 1.2)) : o === "GOOD" ? Math.max(2, Math.round(cur * 2.2)) : Math.max(4, Math.round(cur * 3));
  return Math.min(n, 180);
}
export const days = (n: number) => (n === 1 ? "1 day" : n < 60 ? `${n} days` : `${Math.round(n / 30)} months`);
