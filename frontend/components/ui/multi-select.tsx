"use client";
import * as Popover from "@radix-ui/react-popover";
import { Command } from "cmdk";
import { Check, ChevronDown } from "lucide-react";
import { cn } from "@/lib/utils";

export type Option = { value: string; label: string; hint?: string };

/** Searchable multi-select (used for 470 companies / 170+ topics). */
export function MultiSelect({ label, options, value, onChange, loading }: { label: string; options: Option[]; value: string[]; onChange: (v: string[]) => void; loading?: boolean }) {
  const toggle = (v: string) => onChange(value.includes(v) ? value.filter((x) => x !== v) : [...value, v]);
  return (
    <Popover.Root>
      <Popover.Trigger className={cn("inline-flex h-9 items-center gap-2 rounded-md border border-input bg-card px-3 text-sm hover:bg-muted", value.length > 0 && "border-accent")}>
        {label}
        {value.length > 0 && <span className="tnum rounded bg-accent px-1.5 text-xs text-accent-foreground">{value.length}</span>}
        <ChevronDown className="size-3.5 text-muted-foreground" aria-hidden />
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content align="start" sideOffset={6} className="z-50 w-72 rounded-lg border bg-card p-1 shadow-lg">
          <Command label={label}>
            <Command.Input placeholder={`Search ${label.toLowerCase()}…`} className="h-9 w-full border-b bg-transparent px-2 text-sm outline-none" />
            <Command.List className="max-h-64 overflow-auto p-1">
              <Command.Empty className="px-2 py-6 text-center text-sm text-muted-foreground">{loading ? "Loading…" : "No matches"}</Command.Empty>
              {options.map((o) => (
                <Command.Item key={o.value} value={`${o.label} ${o.value}`} onSelect={() => toggle(o.value)} className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm data-[selected=true]:bg-muted">
                  <Check className={cn("size-3.5", value.includes(o.value) ? "opacity-100" : "opacity-0")} aria-hidden />
                  <span className="flex-1 truncate">{o.label}</span>
                  {o.hint && <span className="tnum text-xs text-muted-foreground">{o.hint}</span>}
                </Command.Item>
              ))}
            </Command.List>
          </Command>
          {value.length > 0 && <button onClick={() => onChange([])} className="mt-1 w-full rounded px-2 py-1.5 text-left text-xs text-muted-foreground hover:bg-muted">Clear selection</button>}
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  );
}
