"use client";
import { Star } from "lucide-react";
import { useAuth } from "@/lib/auth";
import { useFavorites, useToggleFavorite } from "@/lib/hooks";
import { cn } from "@/lib/utils";
import Link from "next/link";

export function FavoriteButton({ slug, name }: { slug: string; name: string }) {
  const { state } = useAuth();
  const favs = useFavorites(state === "authed");
  const t = useToggleFavorite();
  if (state !== "authed") return <Link href="/login" aria-label={`Sign in to favourite ${name}`} className="grid size-8 place-items-center rounded text-muted-foreground hover:bg-muted"><Star className="size-4" /></Link>;
  const on = favs.data?.includes(slug) ?? false;
  return (
    <button onClick={(e) => { e.preventDefault(); t.mutate({ slug, on: !on }); }} aria-pressed={on} aria-label={on ? `Remove ${name} from favourites` : `Favourite ${name}`}
      className="grid size-8 place-items-center rounded hover:bg-muted"><Star className={cn("size-4", on ? "fill-medium text-medium" : "text-muted-foreground")} /></button>
  );
}
