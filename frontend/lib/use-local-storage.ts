"use client";
import { useCallback, useSyncExternalStore } from "react";

const subs = new Set<() => void>();
export function useLocalStorage(key: string, fallback: string): [string, (v: string) => void] {
  const value = useSyncExternalStore(
    (cb) => { subs.add(cb); window.addEventListener("storage", cb); return () => { subs.delete(cb); window.removeEventListener("storage", cb); }; },
    () => window.localStorage.getItem(key) ?? fallback,
    () => fallback,
  );
  const set = useCallback((v: string) => { window.localStorage.setItem(key, v); subs.forEach((s) => s()); }, [key]);
  return [value, set];
}
