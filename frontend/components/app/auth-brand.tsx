import { BarChart3, ListChecks, Trophy } from "lucide-react";
import Link from "next/link";

/** The CodeTrack symbol (C + graduation cap + rising bars + growth arrow) on a white tile so it reads on any background. */
export function LogoMark({ className = "size-10" }: { className?: string }) {
  return (
    // eslint-disable-next-line @next/next/no-img-element -- a tiny static SVG; next/image adds nothing here
    <img src="/logo-symbol.svg" alt="" aria-hidden width={48} height={48} className={`shrink-0 rounded-xl bg-white p-1.5 object-contain shadow-lg shadow-blue-900/20 ring-1 ring-black/5 ${className}`} />
  );
}

const STATS = [["3,393", "problems"], ["470", "companies"], ["28", "design chapters"]] as const;

const FEATURES = [
  { icon: ListChecks, title: "Smart Tracking", text: "Mark a problem once, see it everywhere." },
  { icon: BarChart3, title: "Progress Insights", text: "Streaks, topics and company coverage." },
  { icon: Trophy, title: "Ace Your Interviews", text: "Plans, mock tests and daily practice." },
];

/** Left branding panel (desktop) — dark navy with blue/turquoise glow. */
export function BrandPanel() {
  return (
    <aside className="relative hidden flex-col justify-between overflow-hidden bg-stone-200 bg-cover bg-center p-10 text-white lg:flex xl:p-14 [text-shadow:0_1px_3px_rgba(0,0,0,0.55),0_2px_18px_rgba(0,0,0,0.35)]" style={{ backgroundImage: "url('/auth-workspace.jpg')" }} aria-label="About CodeTrack">
      <div className="relative">
        <Link href="/overview" className="inline-flex items-center gap-3 rounded-lg">
          <LogoMark className="size-12" />
          <span><span className="block text-xl font-semibold leading-none">CodeTrack</span><span className="mt-1 block text-xs tracking-wide text-teal-300">Track • Build • Grow</span></span>
        </Link>
        <h2 className="mt-10 max-w-lg rounded-3xl border border-white/25 bg-black/40 p-6 text-4xl shadow-2xl shadow-black/30 backdrop-blur-md font-semibold leading-tight tracking-tight xl:text-5xl">
          Prepare for the interviews you <span className="text-teal-300">actually</span> have.
        </h2>
        <p className="mt-5 max-w-md rounded-2xl border border-white/20 bg-black/35 p-4 text-base leading-relaxed text-white backdrop-blur-md">Browse the company-wise question lists, track what you have solved once, and see that progress everywhere the problem appears.</p>
        <ul className="mt-8 grid max-w-lg gap-4 sm:grid-cols-3">
          {FEATURES.map(({ icon: Icon, title, text }) => (
            <li key={title} className="rounded-2xl border border-white/30 bg-black/35 p-4 shadow-xl shadow-black/25 backdrop-blur-md transition-colors hover:border-teal-300/60 hover:bg-black/45 transition hover:border-teal-300/40 hover:bg-white/10">
              <span className="mb-3 grid size-9 place-items-center rounded-lg bg-gradient-to-br from-blue-600 to-teal-400"><Icon className="size-4.5" aria-hidden /></span>
              <p className="text-sm font-semibold">{title}</p>
              <p className="mt-1 text-xs leading-snug text-white/90">{text}</p>
            </li>
          ))}
        </ul>
      </div>
      <div className="relative mt-8 space-y-3">
        <dl className="grid max-w-lg grid-cols-3 overflow-hidden rounded-2xl border border-white/25 bg-black/40 text-center shadow-2xl shadow-black/30 backdrop-blur-md">
          {STATS.map(([n, l]) => (
            <div key={l} className="border-r border-white/15 px-3 py-3 last:border-r-0"><dt className="sr-only">{l}</dt><dd className="text-xl font-semibold text-white">{n}</dd><dd className="text-[11px] uppercase tracking-wide text-white/80">{l}</dd></div>
          ))}
        </dl>
        <p className="max-w-md rounded-xl border border-white/20 bg-black/35 px-3 py-2 text-xs text-white backdrop-blur-md">Question metadata comes from a community-maintained list; frequency scores are relative, not interview counts.</p>
      </div>
    </aside>
  );
}

/** Compact brand header shown above the card below the lg breakpoint. */
export function MobileBrand() {
  return (
    <div className="mb-6 flex items-center justify-center gap-3 lg:hidden">
      <LogoMark className="size-9" />
      <span><span className="block text-lg font-semibold leading-none">CodeTrack</span><span className="mt-1 block text-xs text-muted-foreground">Track • Build • Grow</span></span>
    </div>
  );
}
