"use client";
import * as Dropdown from "@radix-ui/react-dropdown-menu";
import { Award, CheckCircle2, Circle, CircleDot, RotateCcw } from "lucide-react";
import Link from "next/link";
import { useAuth } from "@/lib/auth";
import { useSetStatus } from "@/lib/hooks";
import { STATUSES, type Status } from "@/lib/types";
import { cn } from "@/lib/utils";

export const STATUS_ICON: Record<Status, { icon: typeof Circle; cls: string }> = {
  NOT_STARTED: { icon: Circle, cls: "text-muted-foreground" },
  ATTEMPTED: { icon: CircleDot, cls: "text-medium" },
  SOLVED: { icon: CheckCircle2, cls: "text-easy" },
  NEEDS_REVISION: { icon: RotateCcw, cls: "text-hard" },
  MASTERED: { icon: Award, cls: "text-accent" },
};

export function StatusIcon({ status, className }: { status: Status; className?: string }) {
  const { icon: I, cls } = STATUS_ICON[status];
  return <I className={cn("size-4", cls, className)} aria-hidden />;
}

export function StatusMenu({ slug, title, status }: { slug: string; title: string; status?: Status | null }) {
  const { state } = useAuth();
  const set = useSetStatus();
  const current = status ?? "NOT_STARTED";
  const label = STATUSES.find((s) => s.id === current)?.label;
  if (state !== "authed") {
    return <Link href="/login" aria-label={`Sign in to track "${title}"`} title="Sign in to track progress" className="grid size-8 place-items-center rounded hover:bg-muted"><StatusIcon status="NOT_STARTED" /></Link>;
  }
  return (
    <Dropdown.Root>
      <Dropdown.Trigger aria-label={`Status of ${title}: ${label}. Change status`} className="grid size-8 place-items-center rounded hover:bg-muted"><StatusIcon status={current} /></Dropdown.Trigger>
      <Dropdown.Portal>
        <Dropdown.Content align="start" className="z-50 min-w-44 rounded-lg border bg-card p-1 shadow-lg">
          {STATUSES.map((s) => (
            <Dropdown.Item key={s.id} disabled={set.isPending} onSelect={() => { if (s.id !== current) set.mutate({ slug, status: s.id }); }}
              className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted">
              <StatusIcon status={s.id} />{s.label}{s.id === current && <span className="ml-auto text-xs text-muted-foreground">current</span>}
            </Dropdown.Item>))}
        </Dropdown.Content>
      </Dropdown.Portal>
    </Dropdown.Root>
  );
}
