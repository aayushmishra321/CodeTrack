"use client";
import * as Dialog from "@radix-ui/react-dialog";
import * as Dropdown from "@radix-ui/react-dropdown-menu";
import { LogOut, Menu, Monitor, Moon, Search, Settings, Sun, User, X } from "lucide-react";
import { useTheme } from "next-themes";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useAuth } from "@/lib/auth";
import { Button } from "@/components/ui/button";
import { Logo, NavList } from "./sidebar";
import { Avatar } from "./avatar";

export function ThemeToggle() {
  const { theme, setTheme } = useTheme();
  const items = [{ v: "light", l: "Light", i: Sun }, { v: "dark", l: "Dark", i: Moon }, { v: "system", l: "System", i: Monitor }];
  return (
    <Dropdown.Root>
      <Dropdown.Trigger asChild><Button variant="ghost" size="icon" aria-label="Change theme"><Sun className="size-4 dark:hidden" /><Moon className="hidden size-4 dark:block" /></Button></Dropdown.Trigger>
      <Dropdown.Portal>
        <Dropdown.Content align="end" className="z-50 min-w-36 rounded-lg border bg-card p-1 shadow-lg">
          {items.map(({ v, l, i: I }) => (
            <Dropdown.Item key={v} onSelect={() => setTheme(v)} className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted">
              <I className="size-4" aria-hidden />{l}{theme === v && <span className="ml-auto text-accent" aria-label="current">●</span>}
            </Dropdown.Item>))}
        </Dropdown.Content>
      </Dropdown.Portal>
    </Dropdown.Root>
  );
}

function UserMenu() {
  const { user, state, logout } = useAuth();
  const router = useRouter();
  if (state === "loading") return <div className="size-9" aria-hidden />;
  if (!user) return <Button asChild variant="primary" size="sm"><Link href="/login">Sign in</Link></Button>;
  return (
    <Dropdown.Root>
      <Dropdown.Trigger asChild>
        <button aria-label="Account menu" className="rounded-full"><Avatar src={user.avatarUrl} name={user.displayName} /></button>
      </Dropdown.Trigger>
      <Dropdown.Portal>
        <Dropdown.Content align="end" className="z-50 min-w-56 rounded-lg border bg-card p-1 shadow-lg">
          <div className="flex items-center gap-2.5 px-2 py-1.5"><Avatar src={user.avatarUrl} name={user.displayName} className="size-10" /><div className="min-w-0"><p className="truncate text-sm font-medium">{user.displayName}</p><p className="truncate text-xs text-muted-foreground">{user.email}</p></div></div>
          <Dropdown.Separator className="my-1 h-px bg-border" />
          <Dropdown.Item onSelect={() => router.push("/profile")} className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted"><User className="size-4" />Profile</Dropdown.Item>
          <Dropdown.Item onSelect={() => router.push("/settings")} className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted"><Settings className="size-4" />Settings</Dropdown.Item>
          <Dropdown.Item onSelect={async () => { await logout(); router.push("/login"); }} className="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted"><LogOut className="size-4" />Sign out</Dropdown.Item>
        </Dropdown.Content>
      </Dropdown.Portal>
    </Dropdown.Root>
  );
}

export function Topbar({ onSearch }: { onSearch: () => void }) {
  const [mobile, setMobile] = useState(false);
  return (
    <header className="sticky top-3 z-30 mx-3 mt-3 flex h-14 items-center gap-2 rounded-2xl border border-white/50 bg-card px-4 shadow-[var(--depth)] dark:border-white/10 sm:mx-6">
      <Dialog.Root open={mobile} onOpenChange={setMobile}>
        <Dialog.Trigger asChild><Button variant="ghost" size="icon" className="lg:hidden" aria-label="Open navigation"><Menu /></Button></Dialog.Trigger>
        <Dialog.Portal>
          <Dialog.Overlay className="fixed inset-0 z-40 bg-black/40" />
          <Dialog.Content className="fixed inset-y-0 left-0 z-50 w-72 overflow-y-auto border-r bg-sidebar p-4">
            <Dialog.Title className="sr-only">Navigation</Dialog.Title><Dialog.Description className="sr-only">Site sections</Dialog.Description>
            <div className="mb-4 flex items-center justify-between"><Logo /><Dialog.Close asChild><Button variant="ghost" size="icon" aria-label="Close navigation"><X /></Button></Dialog.Close></div>
            <NavList onNavigate={() => setMobile(false)} />
          </Dialog.Content>
        </Dialog.Portal>
      </Dialog.Root>
      <div className="sm:hidden"><Logo compact /></div><div className="mr-2 hidden sm:block"><Logo /></div>
      <button onClick={onSearch} className="flex h-9 min-w-0 flex-1 items-center gap-2 rounded-xl border bg-white/50 px-3 text-left text-sm text-muted-foreground shadow-inner transition hover:bg-white/80 dark:bg-white/5 dark:hover:bg-white/10 sm:max-w-md">
        <Search className="size-4" aria-hidden /><span className="flex-1 truncate">Search problems, companies…</span>
        <kbd className="hidden rounded border bg-muted px-1.5 font-mono text-[11px] sm:block">Ctrl K</kbd>
      </button>
      <div className="ml-auto flex items-center gap-1"><ThemeToggle /><UserMenu /></div>
    </header>
  );
}
