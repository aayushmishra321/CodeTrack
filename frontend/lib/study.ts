"use client";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "./api";
import { onError, useInvalidateAll, useScope } from "./hooks";
import type { ActivityItem, Analytics, Collection, CollectionDetail, Daily, MockAssessment, MockAttempt, MockResult, Note, Outcome, Page, PlanDetail, Plan, PlanToday, RevisionItem, RevisionSummary } from "./types";

type Q = Record<string, string | number | boolean | undefined | null>;

// ---- revision
export function useRevisions(dueOnly: boolean, page: number) {
  const s = useScope();
  return useQuery({ queryKey: ["revisions", s, dueOnly, page], queryFn: () => api<Page<RevisionItem>>("/revisions", { query: { dueOnly, page, size: 25 } }), placeholderData: keepPreviousData });
}
export function useRevisionSummary() { const s = useScope(); return useQuery({ queryKey: ["revision-summary", s], queryFn: () => api<RevisionSummary>("/revisions/summary") }); }
export function useReview() {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: ({ slug, outcome }: { slug: string; outcome: Outcome }) => api<RevisionItem>(`/revisions/${slug}/review`, { method: "POST", body: { outcome } }),
    onSuccess: (r) => { toast.success(`Next review in ${r.intervalDays} day${r.intervalDays === 1 ? "" : "s"}`); return done(); }, onError });
}
export function useSetRevision() {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: ({ slug, on }: { slug: string; on: boolean }) => api(`/revisions/${slug}`, { method: on ? "PUT" : "DELETE" }),
    onSuccess: (_d, v) => { toast.success(v.on ? "Added to revision" : "Removed from revision"); return done(); }, onError });
}

// ---- daily
export function useDaily() { const s = useScope(); return useQuery({ queryKey: ["daily", s], queryFn: () => api<Daily>("/daily") }); }

// ---- plans
export function usePlans() { const s = useScope(); return useQuery({ queryKey: ["plans", s], queryFn: () => api<Plan[]>("/plans") }); }
export function usePlansToday() { const s = useScope(); return useQuery({ queryKey: ["plans-today", s], queryFn: () => api<PlanToday[]>("/plans/today") }); }
export function usePlan(id: string) { const s = useScope(); return useQuery({ queryKey: ["plan", s, id], queryFn: () => api<PlanDetail>(`/plans/${id}`) }); }
export function useCreatePlan() {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: (body: Record<string, unknown>) => api<PlanDetail>("/plans", { method: "POST", body }), onSuccess: () => { toast.success("Plan created"); return done(); }, onError });
}
export function usePlanAction(id: string) {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: (a: "reschedule" | "delete") => a === "reschedule" ? api<PlanDetail>(`/plans/${id}/reschedule`, { method: "POST" }) : api(`/plans/${id}`, { method: "DELETE" }),
    onSuccess: (_d, a) => { toast.success(a === "delete" ? "Plan deleted" : "Plan rescheduled from today"); return done(); }, onError });
}

// ---- mocks
export function useAssessments() { const s = useScope(); return useQuery({ queryKey: ["assessments", s], queryFn: () => api<MockAssessment[]>("/assessments") }); }
export function useAttempts() { const s = useScope(); return useQuery({ queryKey: ["assessments", s, "attempts"], queryFn: () => api<MockAttempt[]>("/assessments/attempts") }); }
export function useAttempt(id: string) { const s = useScope(); return useQuery({ queryKey: ["assessments", s, "attempt", id], queryFn: () => api<MockAttempt>(`/assessments/attempts/${id}`) }); }
export function useCreateAssessment() {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: (body: Record<string, unknown>) => api<MockAssessment>("/assessments", { method: "POST", body }), onSuccess: () => { toast.success("Mock created"); return done(); }, onError });
}
export function useStartAttempt() {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: (id: number) => api<MockAttempt>(`/assessments/${id}/attempts`, { method: "POST" }), onSuccess: () => done(), onError });
}
export function useSubmitAttempt(id: string) {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: (v: { results: MockResult[]; updateProgress: boolean }) => api<MockAttempt>(`/assessments/attempts/${id}/submit`, { method: "POST", body: v }),
    onSuccess: () => { toast.success("Submitted"); return done(); }, onError });
}
export function useDeleteAssessment() {
  const done = useInvalidateAll();
  return useMutation({ mutationFn: (id: number) => api(`/assessments/${id}`, { method: "DELETE" }), onSuccess: () => { toast.success("Mock deleted"); return done(); }, onError });
}

// ---- notes + collections
export function useNotes(q: Q) { const s = useScope(); return useQuery({ queryKey: ["notes", s, q], queryFn: () => api<Page<Note>>("/notes", { query: q }), placeholderData: keepPreviousData }); }
export function useSaveNote() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: ({ id, body }: { id?: number; body: Record<string, unknown> }) => api<Note>(id ? `/notes/${id}` : "/notes", { method: id ? "PUT" : "POST", body }),
    onSuccess: () => { toast.success("Note saved"); return qc.invalidateQueries({ queryKey: ["notes"] }); }, onError });
}
export function useDeleteNote() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: (id: number) => api(`/notes/${id}`, { method: "DELETE" }), onSuccess: () => { toast.success("Note deleted"); return qc.invalidateQueries({ queryKey: ["notes"] }); }, onError });
}
export function useCollections() { const s = useScope(); return useQuery({ queryKey: ["collections", s], queryFn: () => api<Collection[]>("/collections") }); }
export function useCollection(id: string) { const s = useScope(); return useQuery({ queryKey: ["collection", s, id], queryFn: () => api<CollectionDetail>(`/collections/${id}`) }); }
export function useCollectionsContaining(slug: string, enabled: boolean) { const s = useScope(); return useQuery({ queryKey: ["collections", s, "containing", slug], queryFn: () => api<number[]>(`/collections/containing/${slug}`), enabled }); }
export function useCollectionActions() {
  const qc = useQueryClient();
  const refresh = () => Promise.all([qc.invalidateQueries({ queryKey: ["collections"] }), qc.invalidateQueries({ queryKey: ["collection"] })]);
  return {
    create: useMutation({ mutationFn: (b: { name: string; description?: string }) => api<Collection>("/collections", { method: "POST", body: b }), onSuccess: () => { toast.success("Collection created"); return refresh(); }, onError }),
    add: useMutation({ mutationFn: ({ id, slug }: { id: number; slug: string }) => api(`/collections/${id}/problems`, { method: "POST", body: { slugs: [slug] } }), onSuccess: () => { toast.success("Added to collection"); return refresh(); }, onError }),
    remove: useMutation({ mutationFn: ({ id, slug }: { id: number; slug: string }) => api(`/collections/${id}/problems/${slug}`, { method: "DELETE" }), onSuccess: () => refresh(), onError }),
    del: useMutation({ mutationFn: (id: number) => api(`/collections/${id}`, { method: "DELETE" }), onSuccess: () => { toast.success("Collection deleted"); return refresh(); }, onError }),
  };
}

// ---- analytics + activity
export function useAnalytics() { const s = useScope(); return useQuery({ queryKey: ["analytics", s], queryFn: () => api<Analytics>("/analytics") }); }
export function useActivity(type: string, page: number) {
  const s = useScope();
  return useQuery({ queryKey: ["activity", s, type, page], queryFn: () => api<Page<ActivityItem>>("/activity", { query: { type: type || undefined, page, size: 25 } }), placeholderData: keepPreviousData });
}
