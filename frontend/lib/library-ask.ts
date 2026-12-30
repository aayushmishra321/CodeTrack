"use client";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "./api";

export type AskTurn = { role: "user" | "assistant"; text: string };
export type AskSource = { n: number; title: string; href: string; subject: string; section: string; heading: string };
export type AskReply = { answer: string; sources: AskSource[]; grounded: boolean; remainingToday: number; advisory: true };
export type AskStatus = { enabled: boolean; model: string | null; dailyLimit: number; usedToday: number; maxQuestionChars: number };

/** A note page address such as /library/os/interview/paging (anything else is ignored by the server as well). */
export const NOTE_HREF = /^\/library\/[a-z0-9-]+\/[a-z0-9-]+\/[a-z0-9-]+$/;

export function useAskStatus() { return useQuery({ queryKey: ["library-ask-status"], queryFn: () => api<AskStatus>("/library/status"), staleTime: 15_000 }); }

export function useAskLibrary() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: { question: string; history: AskTurn[]; focus?: string }) => api<AskReply>("/library/ask", { method: "POST", body: b }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["library-ask-status"] }),
    onError: (e) => toast.error(e instanceof Error ? e.message : "The library assistant could not answer"),
  });
}
