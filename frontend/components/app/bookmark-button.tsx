"use client";
import { Bookmark } from "lucide-react";
import Link from "next/link";
import { useAuth } from "@/lib/auth";
import { useToggleBookmark } from "@/lib/hooks";
import { cn } from "@/lib/utils";

export function BookmarkButton({ slug, title, on }: { slug: string; title: string; on?: boolean | null }) {
  const { state } = useAuth();
  const t = useToggleBookmark();
  if (state !== "authed") return <Link href="/login" aria-label={`Sign in to bookmark "${title}"`} className="grid size-8 place-items-center rounded text-muted-foreground hover:bg-muted"><Bookmark className="size-4" /></Link>;
  return (
    <button onClick={() => t.mutate({ slug, on: !on })} disabled={t.isPending} aria-pressed={!!on} aria-label={on ? `Remove bookmark: ${title}` : `Bookmark ${title}`}
      className="grid size-8 place-items-center rounded hover:bg-muted"><Bookmark className={cn("size-4", on ? "fill-accent text-accent" : "text-muted-foreground")} /></button>
  );
}
