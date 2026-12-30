"use client";
import { useState } from "react";
import { cn } from "@/lib/utils";

/** Profile picture with an initial as fallback (no picture, or the image fails to load). */
export function Avatar({ src, name, className }: { src?: string | null; name: string; className?: string }) {
  const [failed, setFailed] = useState<string | null>(null);
  const show = !!src && failed !== src;
  return (
    <span className={cn("grid size-9 shrink-0 place-items-center overflow-hidden rounded-full bg-accent-soft text-sm font-semibold text-accent", className)}>
      {show
        // eslint-disable-next-line @next/next/no-img-element -- remote avatar (Google); referrer withheld so hot-link protection doesn't blank it
        ? <img src={src!} alt="" referrerPolicy="no-referrer" className="size-full object-cover" onError={() => setFailed(src!)} />
        : <span aria-hidden>{name.slice(0, 1).toUpperCase() || "?"}</span>}
    </span>
  );
}
