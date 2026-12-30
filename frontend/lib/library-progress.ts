"use client";
import { useCallback, useMemo } from "react";
import { useLocalStorage } from "@/lib/use-local-storage";

const KEY = "ct-library-read";

/** Which library chapters the reader has finished. Stored per browser (these are public notes, not account data). */
export function useReadChapters() {
  const [raw, setRaw] = useLocalStorage(KEY, "[]");
  const read = useMemo(() => {
    try { const v = JSON.parse(raw); return new Set<string>(Array.isArray(v) ? v.filter((s): s is string => typeof s === "string") : []); } catch { return new Set<string>(); }
  }, [raw]);
  const toggle = useCallback((slug: string) => {
    const next = new Set(read);
    if (!next.delete(slug)) next.add(slug);
    setRaw(JSON.stringify([...next]));
  }, [read, setRaw]);
  return { read, toggle };
}
