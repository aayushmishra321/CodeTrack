"use client";
import Link from "next/link";
import { StatusMenu } from "@/components/app/status-menu";
import { DifficultyBadge } from "@/components/ui/badge";
import type { Difficulty, Status } from "@/lib/types";

/** A compact problem row: status control, title link, difficulty, plus optional trailing content. */
export function ProblemLine({ slug, title, difficulty, status, children }: { slug: string; title: string; difficulty: Difficulty; status?: Status; children?: React.ReactNode }) {
  return (
    <li className="flex flex-wrap items-center gap-x-3 gap-y-2 py-2.5">
      <StatusMenu slug={slug} title={title} status={status} />
      <Link href={`/problems/${slug}`} className="min-w-0 flex-1 basis-40 truncate font-medium hover:text-accent hover:underline">{title}</Link>
      <DifficultyBadge difficulty={difficulty} />
      {children}
    </li>
  );
}
