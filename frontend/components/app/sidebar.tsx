"use client";
import { PanelLeftClose, PanelLeftOpen } from "lucide-react";
import { LogoMark } from "@/components/app/auth-brand";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { NAV } from "@/lib/nav";
import { useAuth } from "@/lib/auth";
import { useLocalStorage } from "@/lib/use-local-storage";
import { cn } from "@/lib/utils";

export function Logo({ compact }: { compact?: boolean }) {
  return (
    <Link href="/overview" className="group flex items-center gap-2.5 font-semibold tracking-tight" aria-label="CodeTrack home">
      <LogoMark className="size-9 transition-transform duration-300 group-hover:-rotate-6 group-hover:scale-105" />
      {!compact && <span className="text-[1.05rem] leading-none"><span>Code</span><span className="bg-gradient-to-r from-blue-600 to-teal-500 bg-clip-text text-transparent">Track</span></span>}
    </Link>
  );
}

export function NavList({ collapsed = false, onNavigate }: { collapsed?: boolean; onNavigate?: () => void }) {
  const path = usePathname();
  const { state, user } = useAuth();
  const isAdmin = user?.roles.includes("ADMIN") ?? false;
  return (
    <nav aria-label="Main" className="flex flex-col gap-0.5">
      {NAV.filter((n) => !n.admin || isAdmin).map((n) => {
        const Icon = n.icon;
        const active = path === n.href || path.startsWith(n.href + "/");
        const base = cn("group/nav flex h-10 items-center gap-3 rounded-xl px-2.5 text-sm transition-colors duration-200", collapsed && "justify-center px-0");
        if (n.phase) {
          return (
            <span key={n.href} aria-disabled="true" title={`${n.label} - arrives in ${n.phase}`} className={cn(base, "cursor-not-allowed text-muted-foreground/70")}>
              <Icon className="size-4 shrink-0" aria-hidden />
              {!collapsed && <><span className="flex-1 truncate">{n.label}</span><span className="rounded bg-muted px-1.5 text-[10px] uppercase tracking-wide">Soon</span></>}
              {collapsed && <span className="sr-only">{n.label} (coming soon)</span>}
            </span>
          );
        }
        const href = n.auth && state === "anon" ? `/login?next=${n.href}` : n.href;
        return (
          <Link key={n.href} href={href} onClick={onNavigate} aria-current={active ? "page" : undefined} title={collapsed ? n.label : undefined}
            className={cn(base, active ? "btn-3d font-medium" : "text-foreground/80 hover:bg-white/60 hover:shadow-sm dark:hover:bg-white/10")}>
            <Icon className="size-4 shrink-0" aria-hidden />
            {!collapsed ? <span className="truncate">{n.label}</span> : <span className="sr-only">{n.label}</span>}
          </Link>
        );
      })}
    </nav>
  );
}

export function Sidebar() {
  const [pref, setPref] = useLocalStorage("ct-sidebar", "open");
  const collapsed = pref === "collapsed";
  return (
    <aside className={cn("sticky top-0 m-3 mr-0 hidden h-[calc(100vh-1.5rem)] shrink-0 flex-col rounded-3xl border border-white/50 bg-sidebar py-4 shadow-[var(--depth)] transition-[width] duration-200 dark:border-white/10 lg:flex", collapsed ? "w-16 px-2" : "w-60 px-3")}>
      <div className={cn("mb-4 flex items-center", collapsed ? "justify-center" : "justify-between px-1")}>
        <Logo compact={collapsed} />
      </div>
      <div className="flex-1 overflow-y-auto"><NavList collapsed={collapsed} /></div>
      <button onClick={() => setPref(collapsed ? "open" : "collapsed")} aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
        className="mt-2 flex h-9 items-center gap-3 rounded-xl px-2.5 text-sm text-muted-foreground transition hover:bg-white/60 dark:hover:bg-white/10">
        {collapsed ? <PanelLeftOpen className="mx-auto size-4" /> : <><PanelLeftClose className="size-4" /><span>Collapse</span></>}
      </button>
    </aside>
  );
}
