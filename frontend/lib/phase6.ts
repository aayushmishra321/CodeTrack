"use client";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "./api";
import type { Lang } from "./practice";

/* ---------- gamification ---------- */
export type Achievement = { code: string; name: string; description: string; xpReward: number; earnedAt?: string };
export type GamificationSummary = { xp: number; weeklyXp: number; level: number; xpIntoLevel: number; xpForNextLevel: number; verifiedSolved: number; earned: Achievement[]; locked: Achievement[] };
export type BoardEntry = { rank: number; displayName: string; xp: number; level: number; me: boolean };
export type Board = { period: "WEEK" | "ALL"; entries: BoardEntry[]; me: { xp: number; level: number; rank: number | null; optedIn: boolean } };
export function useGamification() { return useQuery({ queryKey: ["gamification"], queryFn: () => api<GamificationSummary>("/gamification") }); }
export function useLeaderboard(period: "WEEK" | "ALL") { return useQuery({ queryKey: ["leaderboard", period], queryFn: () => api<Board>("/leaderboard", { query: { period } }), placeholderData: keepPreviousData }); }

/* ---------- mentor ---------- */
export type MentorKind = "HINT" | "REVIEW" | "DRY_RUN" | "INTERVIEW" | "RECOMMEND" | "CHAT";
export const KINDS: { id: MentorKind; label: string; help: string; problem: boolean; code: boolean }[] = [
  { id: "HINT", label: "Hint", help: "A nudge that does not give the answer away.", problem: true, code: false },
  { id: "REVIEW", label: "Review my code", help: "Feedback on correctness, complexity and style.", problem: true, code: true },
  { id: "DRY_RUN", label: "Dry run", help: "Walk my code through an example, step by step.", problem: true, code: true },
  { id: "INTERVIEW", label: "Interview practice", help: "Follow-up questions an interviewer might ask.", problem: false, code: false },
  { id: "RECOMMEND", label: "What next?", help: "Suggestions based on counts of your progress.", problem: false, code: false },
  { id: "CHAT", label: "Ask anything", help: "General DSA questions.", problem: false, code: false },
];
export type MentorStatus = { enabled: boolean; model: string; dailyLimit: number; usedToday: number; maxMessageChars: number; maxCodeChars: number };
export type MentorMessage = { role: "user" | "assistant"; text: string; at: string; codeAttached: boolean };
export type MentorConversation = { id: number; kind: MentorKind; problemSlug?: string; problemTitle?: string; updatedAt: string; preview: string };
export type MentorDetail = { conversation: MentorConversation; messages: MentorMessage[] };
export type MentorReply = { conversationId: number; kind: MentorKind; reply: string; remainingToday: number; advisory: true };
export function useMentorStatus() { return useQuery({ queryKey: ["mentor-status"], queryFn: () => api<MentorStatus>("/mentor/status"), staleTime: 15_000 }); }
export function useConversations() { return useQuery({ queryKey: ["mentor-conversations"], queryFn: () => api<MentorConversation[]>("/mentor/conversations") }); }
export function useConversation(id: number | null) { return useQuery({ queryKey: ["mentor-conversation", id], enabled: id !== null, queryFn: () => api<MentorDetail>(`/mentor/conversations/${id}`) }); }
export function useAsk() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: { kind: MentorKind; message: string; problemSlug?: string; conversationId?: number; code?: string; language?: Lang }) => api<MentorReply>("/mentor/messages", { method: "POST", body: b }),
    onSuccess: (r) => { for (const k of ["mentor-status", "mentor-conversations"]) qc.invalidateQueries({ queryKey: [k] }); qc.invalidateQueries({ queryKey: ["mentor-conversation", r.conversationId] }); },
    onError: (e) => toast.error(e instanceof Error ? e.message : "The mentor could not answer"),
  });
}
export function useDeleteConversation() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: (id: number) => api<void>(`/mentor/conversations/${id}`, { method: "DELETE" }), onSuccess: () => qc.invalidateQueries({ queryKey: ["mentor-conversations"] }) });
}

/* ---------- admin ---------- */
export type Paged<T> = { items: T[]; total: number; page: number; size: number };
export type AdminOverview = {
  users: { total: number; enabled: number; emailVerified: number; signupsLast7Days: number; admins: number; activeLast7Days: number };
  judgedSubmissionsLast24h: Record<string, number>; nativeProblems: number; catalog: { problems: number; companies: number }; aiRequestsToday: number;
  lastImport: { id: number; mode: string; status: string; startedAt: string; finishedAt?: string; rowsImported: number; failureMessage?: string } | null;
  services: { codeExecution: boolean; aiMentor: boolean };
};
export type AdminUser = { id: number; email: string; displayName: string; admin: boolean; enabled: boolean; emailVerified: boolean; createdAt: string; lastActivity?: string; judgedSubmissions: number };
export type AuditRow = { id: number; at: string; actorId?: number; actorEmail?: string; action: string; entityType?: string; entityId?: string; details?: string; ip?: string };
export type AdminPractice = { slug: string; title: string; difficulty: string; tests: number; validated: number; hasReference: boolean; submissions: number; accepted: number; license?: string };
export type ImportRow = { id: number; mode: string; status: string; trigger?: string; started_at: string; finished_at?: string; rows_imported?: number; failure_message?: string };
export function useAdminOverview() { return useQuery({ queryKey: ["admin-overview"], queryFn: () => api<AdminOverview>("/admin/overview") }); }
export function useAdminUsers(q: string, page: number) { return useQuery({ queryKey: ["admin-users", q, page], queryFn: () => api<Paged<AdminUser>>("/admin/users", { query: { q: q || undefined, page, size: 20 } }), placeholderData: keepPreviousData }); }
export function usePatchUser() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { id: number; enabled?: boolean; admin?: boolean }) => api<AdminUser>(`/admin/users/${v.id}`, { method: "PATCH", body: { enabled: v.enabled, admin: v.admin } }),
    onSuccess: () => { for (const k of ["admin-users", "admin-overview", "admin-audit"]) qc.invalidateQueries({ queryKey: [k] }); toast.success("User updated"); },
    onError: (e) => toast.error(e instanceof Error ? e.message : "Update failed"),
  });
}
export function useAdminAudit(action: string, page: number) { return useQuery({ queryKey: ["admin-audit", action, page], queryFn: () => api<Paged<AuditRow>>("/admin/audit", { query: { action: action || undefined, page, size: 25 } }), placeholderData: keepPreviousData }); }
export function useAdminPractice() { return useQuery({ queryKey: ["admin-practice"], queryFn: () => api<AdminPractice[]>("/admin/practice") }); }
export function useImports(page: number) { return useQuery({ queryKey: ["admin-imports", page], queryFn: () => api<Paged<ImportRow>>("/admin/imports", { query: { page, size: 10 } }), refetchInterval: (q) => (q.state.data?.items.some((i) => i.status === "RUNNING") ? 3000 : false) }); }
export function useTriggerImport() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (mode: "INCREMENTAL" | "FULL") => api<{ importId: number }>("/admin/imports", { method: "POST", body: { mode } }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["admin-imports"] }); qc.invalidateQueries({ queryKey: ["admin-audit"] }); toast.success("Import started"); },
    onError: (e) => toast.error(e instanceof Error ? e.message : "Could not start the import"),
  });
}
