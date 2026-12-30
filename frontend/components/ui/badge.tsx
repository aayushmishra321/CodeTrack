import { cn, titleCase } from "@/lib/utils";
import type { Difficulty, Status } from "@/lib/types";

export function Badge({ className, ...p }: React.HTMLAttributes<HTMLSpanElement>) {
  return <span className={cn("inline-flex items-center rounded-full bg-muted px-2.5 py-0.5 text-xs font-medium text-muted-foreground", className)} {...p} />;
}

const DIFF: Record<Difficulty, string> = { EASY: "bg-easy-soft text-easy", MEDIUM: "bg-medium-soft text-medium", HARD: "bg-hard-soft text-hard" };
export function DifficultyBadge({ difficulty }: { difficulty: Difficulty }) {
  return <span className={cn("inline-flex w-[4.5rem] justify-center rounded-full px-2 py-0.5 text-xs font-semibold", DIFF[difficulty])}>{titleCase(difficulty)}</span>;
}

const STATUS: Record<Status, string> = {
  NOT_STARTED: "bg-muted text-muted-foreground", ATTEMPTED: "bg-medium-soft text-medium", SOLVED: "bg-easy-soft text-easy",
  NEEDS_REVISION: "bg-hard-soft text-hard", MASTERED: "bg-accent-soft text-accent",
};
export function StatusBadge({ status }: { status: Status }) {
  return <span className={cn("inline-flex rounded-full px-2.5 py-0.5 text-xs font-medium", STATUS[status])}>{titleCase(status)}</span>;
}
