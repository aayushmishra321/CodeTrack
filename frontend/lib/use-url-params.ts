"use client";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback } from "react";

/** Filters live in the URL so views are shareable, bookmarkable and survive back/forward. */
export function useUrlParams() {
  const sp = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const update = useCallback((patch: Record<string, string | string[] | null | undefined>, keepPage = false) => {
    const p = new URLSearchParams(sp.toString());
    for (const [k, v] of Object.entries(patch)) {
      p.delete(k);
      if (v == null || v === "" || (Array.isArray(v) && v.length === 0)) continue;
      (Array.isArray(v) ? v : [v]).forEach((x) => p.append(k, x));
    }
    if (!keepPage && !("page" in patch)) p.delete("page");
    const s = p.toString();
    router.replace(s ? `${pathname}?${s}` : pathname, { scroll: false });
  }, [sp, router, pathname]);
  return { sp, update };
}
