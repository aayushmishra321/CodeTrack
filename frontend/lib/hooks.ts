"use client";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api, ApiError } from "./api";
import { useAuth } from "./auth";
import type { CompanyCard, CompanyDetail, Dashboard, DatasetInfo, Page, ProblemDetail, ProblemRow, Progress, Status, TopicCard } from "./types";

type Q = Record<string, string | number | boolean | undefined | null | (string | number)[]>;

/** Every query key includes the auth state so user-specific fields (status, bookmarks) never leak across logins. */
export function useScope() { const { state, user } = useAuth(); return `${state}:${user?.id ?? 0}`; }

export function useCompanies(query: Q) {
  const s = useScope();
  return useQuery({ queryKey: ["companies", s, query], queryFn: () => api<Page<CompanyCard>>("/companies", { query }), placeholderData: keepPreviousData });
}
export function useCompany(slug: string) {
  const s = useScope();
  return useQuery({ queryKey: ["company", s, slug], queryFn: () => api<CompanyDetail>(`/companies/${slug}`), retry: (n, e) => !(e instanceof ApiError && e.status === 404) && n < 2 });
}
export function useProblems(query: Q, path = "/problems") {
  const s = useScope();
  return useQuery({ queryKey: ["problems", s, path, query], queryFn: () => api<Page<ProblemRow>>(path, { query }), placeholderData: keepPreviousData });
}
export function useProblem(slug: string) {
  const s = useScope();
  return useQuery({ queryKey: ["problem", s, slug], queryFn: () => api<ProblemDetail>(`/problems/${slug}`), retry: (n, e) => !(e instanceof ApiError && e.status === 404) && n < 2 });
}
export function useTopics() {
  const s = useScope();
  return useQuery({ queryKey: ["topics", s], queryFn: () => api<TopicCard[]>("/topics"), staleTime: 60_000 });
}
export function useDashboard() { return useQuery({ queryKey: ["dashboard"], queryFn: () => api<Dashboard>("/dashboard") }); }
export function useDatasetInfo() { return useQuery({ queryKey: ["dataset"], queryFn: () => api<DatasetInfo>("/dataset/info"), staleTime: 300_000 }); }
export function useProgress(slug: string, enabled: boolean) {
  return useQuery({ queryKey: ["progress", slug], queryFn: () => api<Progress>(`/progress/${slug}`), enabled });
}
export function useFavorites(enabled: boolean) {
  return useQuery({ queryKey: ["favorites"], queryFn: () => api<string[]>("/users/me/favorite-companies"), enabled });
}
export function useBookmarkSlugs(enabled: boolean) {
  return useQuery({ queryKey: ["bookmark-slugs"], queryFn: () => api<string[]>("/bookmarks"), enabled });
}

export function onError(e: unknown) { toast.error(e instanceof Error ? e.message : "Something went wrong"); }

/** Progress is stored per problem, so after any change every list/page is refetched and shows the same state. */
export function useInvalidateAll() {
  const qc = useQueryClient();
  return () => Promise.all(["problems", "problem", "companies", "company", "topics", "dashboard", "progress", "bookmark-slugs", "revisions", "revision-summary", "daily", "plans", "plan", "plans-today", "analytics", "activity", "collection", "assessments"].map((k) => qc.invalidateQueries({ queryKey: [k] })));
}

export function useSetStatus() {
  const done = useInvalidateAll();
  return useMutation({
    mutationFn: ({ slug, status }: { slug: string; status: Status }) => api<Progress>(`/progress/${slug}`, { method: "PUT", body: { status } }),
    onSuccess: (p) => { toast.success(`Marked "${p.title}" as ${p.status.replace("_", " ").toLowerCase()}`); return done(); },
    onError,
  });
}
export function useUpdateProgress() {
  const done = useInvalidateAll();
  return useMutation({
    mutationFn: ({ slug, body }: { slug: string; body: Record<string, unknown> }) => api<Progress>(`/progress/${slug}`, { method: "PUT", body }),
    onSuccess: () => { toast.success("Progress saved"); return done(); }, onError,
  });
}
export function useRecordAttempt() {
  const done = useInvalidateAll();
  return useMutation({
    mutationFn: ({ slug, seconds, language }: { slug: string; seconds?: number; language?: string }) => api<Progress>(`/progress/${slug}/attempts`, { method: "POST", body: { timeSpentSeconds: seconds, language } }),
    onSuccess: () => { toast.success("Attempt recorded"); return done(); }, onError,
  });
}
export function useBulkStatus() {
  const done = useInvalidateAll();
  return useMutation({
    mutationFn: ({ slugs, status }: { slugs: string[]; status: Status }) => api<{ updated: number }>("/progress/bulk", { method: "POST", body: { slugs, status } }),
    onSuccess: (r) => { toast.success(`Updated ${r.updated} problems`); return done(); }, onError,
  });
}
export function useToggleBookmark() {
  const done = useInvalidateAll();
  return useMutation({
    mutationFn: ({ slug, on }: { slug: string; on: boolean }) => api(`/bookmarks/${slug}`, { method: on ? "PUT" : "DELETE" }),
    onSuccess: (_d, v) => { toast.success(v.on ? "Bookmarked" : "Bookmark removed"); return done(); }, onError,
  });
}
export function useBulkBookmark() {
  const done = useInvalidateAll();
  return useMutation({
    mutationFn: (slugs: string[]) => api<{ added: number }>("/bookmarks/bulk", { method: "POST", body: { slugs } }),
    onSuccess: (r) => { toast.success(`Bookmarked ${r.added} new problems`); return done(); }, onError,
  });
}
export function useToggleFavorite() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ slug, on }: { slug: string; on: boolean }) => api(`/users/me/favorite-companies/${slug}`, { method: on ? "PUT" : "DELETE" }),
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: ["favorites"] }), qc.invalidateQueries({ queryKey: ["dashboard"] })]), onError,
  });
}

/** All companies (names only) for filter dropdowns; the API pages at 100 so this walks the pages once and caches. */
export function useAllCompanies() {
  return useQuery({
    queryKey: ["all-companies"], staleTime: 600_000,
    queryFn: async () => {
      const out: CompanyCard[] = [];
      for (let page = 0; ; page++) {
        const r = await api<Page<CompanyCard>>("/companies", { query: { size: 100, page } });
        out.push(...r.items);
        if (out.length >= r.total || r.items.length === 0) break;
      }
      return out;
    },
  });
}
