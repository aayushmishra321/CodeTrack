"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api, ApiError } from "./api";

export type Lang = "java" | "python" | "cpp" | "javascript";
export const LANGS: { id: Lang; label: string; monaco: string }[] = [
  { id: "python", label: "Python", monaco: "python" },
  { id: "java", label: "Java", monaco: "java" },
  { id: "cpp", label: "C++", monaco: "cpp" },
  { id: "javascript", label: "JavaScript", monaco: "javascript" },
];

export type Sample = { input: string; expectedOutput: string; explanation?: string };
export type Practice = {
  available: boolean; slug: string; title: string; difficulty: "EASY" | "MEDIUM" | "HARD";
  statementMd?: string; inputFormatMd?: string; starterCode?: Partial<Record<Lang, string>>;
  timeLimitMs?: number; memoryLimitKb?: number; license?: string; author?: string; samples?: Sample[]; totalTests?: number; languages?: Lang[];
};
export type PracticeListing = { slug: string; title: string; difficulty: "EASY" | "MEDIUM" | "HARD"; tests: number };
export type RunOutcome = "OK" | "TIME_LIMIT" | "MEMORY_LIMIT" | "COMPILE_ERROR" | "RUNTIME_ERROR";
export type RunResult = { outcome: RunOutcome; stdout: string; message: string; timeMs?: number; memoryKb?: number; verified: false };
export type Verdict = "PASSED" | "WRONG_ANSWER" | "COMPILATION_ERROR" | "RUNTIME_ERROR" | "TIME_LIMIT_EXCEEDED" | "MEMORY_LIMIT_EXCEEDED";
export type CaseResult = { index: number; hidden: boolean; verdict: Verdict; input?: string; expected?: string; actual?: string; message?: string; timeMs?: number; memoryKb?: number };
export type SamplesResult = { allPassed: boolean; cases: CaseResult[]; verified: false };
export type SubmitResult = { submissionId: number; status: Exclude<Verdict, "PASSED"> | "ACCEPTED"; verified: true; passed: number; total: number; runtimeMs?: number; memoryKb?: number; detail?: string; failing?: CaseResult; createdAt: string; xpAwarded?: number; achievements?: string[] };
export type SubmissionRow = { id: number; problemSlug: string; problemTitle: string; language: Lang; status: SubmitResult["status"]; verified: boolean; testsPassed?: number; testsTotal?: number; runtimeMs?: number; memoryKb?: number; createdAt: string };
export type Draft = { language: Lang; code: string; updatedAt: string };

export const STATUS_LABEL: Record<string, string> = {
  ACCEPTED: "Accepted", WRONG_ANSWER: "Wrong answer", COMPILATION_ERROR: "Compilation error", RUNTIME_ERROR: "Runtime error",
  TIME_LIMIT_EXCEEDED: "Time limit exceeded", MEMORY_LIMIT_EXCEEDED: "Memory limit exceeded", PASSED: "Passed",
  OK: "Finished", TIME_LIMIT: "Time limit exceeded", MEMORY_LIMIT: "Memory limit exceeded", COMPILE_ERROR: "Compilation error",
};

export function usePracticeStatus() { return useQuery({ queryKey: ["practice-status"], queryFn: () => api<{ executionEnabled: boolean; languages: Lang[] }>("/practice/status"), staleTime: 30_000 }); }
export function usePracticeList() { return useQuery({ queryKey: ["practice-list"], queryFn: () => api<PracticeListing[]>("/practice"), staleTime: 60_000 }); }
export function usePractice(slug: string) {
  return useQuery({ queryKey: ["practice", slug], queryFn: () => api<Practice>(`/practice/${slug}`), retry: (n, e) => !(e instanceof ApiError && e.status === 404) && n < 2 });
}
export function useDrafts(slug: string) { return useQuery({ queryKey: ["drafts", slug], queryFn: () => api<Draft[]>(`/drafts/${slug}`), staleTime: Infinity, gcTime: 0 }); }
export function saveDraft(slug: string, language: Lang, code: string) { return api<Draft>(`/drafts/${slug}/${language}`, { method: "PUT", body: { code } }); }
export function resetDraft(slug: string, language: Lang) { return api<void>(`/drafts/${slug}/${language}`, { method: "DELETE" }); }

const onError = (e: unknown) => toast.error(e instanceof Error ? e.message : "Something went wrong");
export function useRun() { return useMutation({ mutationFn: (b: { language: Lang; code: string; stdin: string }) => api<RunResult>("/execution/run", { method: "POST", body: b }), onError }); }
export function useRunSamples(slug: string) { return useMutation({ mutationFn: (b: { language: Lang; code: string }) => api<SamplesResult>(`/practice/${slug}/samples`, { method: "POST", body: b }), onError }); }
export function useSubmit(slug: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: { language: Lang; code: string }) => api<SubmitResult>(`/practice/${slug}/submit`, { method: "POST", body: b }),
    onSuccess: () => { for (const k of ["gamification", "leaderboard", "judged", "progress", "dashboard", "problems", "problem", "activity", "revision", "daily"]) qc.invalidateQueries({ queryKey: [k] }); }, onError,
  });
}
export function useJudged(slug?: string, limit = 20) {
  return useQuery({ queryKey: ["judged", slug ?? "all", limit], queryFn: () => api<SubmissionRow[]>(slug ? `/practice/${slug}/submissions` : "/submissions/judged", { query: { limit } }) });
}
export function useJudgedDetail(id: number | null) {
  return useQuery({ queryKey: ["judged-detail", id], enabled: id !== null, queryFn: () => api<{ row: SubmissionRow; code: string; detail?: string }>(`/submissions/judged/${id}`) });
}
