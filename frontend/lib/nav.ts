import { BarChart3, BookOpenText, Bookmark, Building2, CalendarRange, Code2, Flame, History, Layers, LayoutDashboard, Library, RefreshCcw, Settings, ShieldCheck, Sparkles, StickyNote, Timer, Trophy, User, type LucideIcon } from "lucide-react";

export type NavItem = { href: string; label: string; icon: LucideIcon; phase?: string; auth?: boolean; admin?: boolean };

/** All 17 sections from the brief. Items without a page yet carry the phase that delivers them and render disabled ("Soon"). */
export const NAV: NavItem[] = [
  { href: "/overview", label: "Overview", icon: LayoutDashboard, auth: true },
  { href: "/problems", label: "Problem Bank", icon: Library },
  { href: "/companies", label: "Companies", icon: Building2 },
  { href: "/topics", label: "DSA Topics", icon: Layers },
  { href: "/library", label: "Study Library", icon: BookOpenText },
  { href: "/workspace", label: "Coding Workspace", icon: Code2, auth: true },
  { href: "/plans", label: "Study Plans", icon: CalendarRange, auth: true },
  { href: "/daily", label: "Daily Challenge", icon: Flame, auth: true },
  { href: "/mocks", label: "Mock Assessments", icon: Timer, auth: true },
  { href: "/revision", label: "Revision Center", icon: RefreshCcw, auth: true },
  { href: "/mentor", label: "AI Mentor", icon: Sparkles, auth: true },
  { href: "/submissions", label: "Submissions", icon: History, auth: true },
  { href: "/bookmarks", label: "Bookmarks", icon: Bookmark, auth: true },
  { href: "/notes", label: "Notes", icon: StickyNote, auth: true },
  { href: "/analytics", label: "Analytics", icon: BarChart3, auth: true },
  { href: "/leaderboard", label: "Leaderboard", icon: Trophy, auth: true },
  { href: "/profile", label: "Profile", icon: User, auth: true },
  { href: "/settings", label: "Settings", icon: Settings, auth: true },
  { href: "/admin", label: "Admin", icon: ShieldCheck, auth: true, admin: true },
];
