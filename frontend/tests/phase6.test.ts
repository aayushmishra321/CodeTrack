import { describe, expect, it } from "vitest";
import { KINDS } from "@/lib/phase6";
import { NAV } from "@/lib/nav";
import { days, nextInterval, planSession, type Progress, type QuizCard } from "@/lib/library-quiz";

describe("phase 6 constants", () => {
  it("mentor kinds match the backend and flag what each needs", () => {
    expect(KINDS.map((k) => k.id).sort()).toEqual(["CHAT", "DRY_RUN", "HINT", "INTERVIEW", "RECOMMEND", "REVIEW"]);
    for (const k of KINDS.filter((x) => x.code)) expect(k.problem).toBe(true);   // code review always needs a problem
  });
  it("no navigation item is left as 'Soon' and Admin is admin-only", () => {
    expect(NAV.filter((n) => n.phase)).toEqual([]);
    expect(NAV.find((n) => n.href === "/admin")?.admin).toBe(true);
    expect(NAV.filter((n) => n.admin)).toHaveLength(1);
  });
});

describe("library quiz scheduling", () => {
  const card = (id: string, href: string): QuizCard => ({ id, href, q: id, a: "answer", noteTitle: href, subject: "os" });
  const prog = (id: string, dueAt: string, due: boolean): Progress => ({ id, href: "/library/os/interview/a", dueAt, intervalDays: 2, reviewCount: 1, lapses: 0, due });
  const cards = [card("a1", "/library/os/interview/a"), card("a2", "/library/os/interview/a"), card("a3", "/library/os/interview/a"), card("b1", "/library/os/interview/b"), card("b2", "/library/os/interview/b")];

  it("puts due cards first (most overdue first), skips ones scheduled for later, then adds new cards", () => {
    const p = planSession(cards, [prog("a2", "2026-01-02T00:00:00Z", true), prog("a1", "2026-01-01T00:00:00Z", true), prog("a3", "2099-01-01T00:00:00Z", false)], { newLimit: 10 });
    expect(p.due.map((c) => c.id)).toEqual(["a1", "a2"]);
    expect(p.fresh.map((c) => c.id)).toEqual(["b1", "b2"]);       // a3 is learned but not due, so it is in neither list
    expect(p.dueTotal).toBe(2); expect(p.freshTotal).toBe(2);
  });
  it("interleaves new cards across notes and respects the limits", () => {
    const p = planSession(cards, [], { newLimit: 4, maxDue: 1 });
    expect(p.fresh.map((c) => c.id)).toEqual(["a1", "b1", "a2", "b2"]);
    expect(p.freshTotal).toBe(5);
  });
  it("can be limited to one note", () => {
    const p = planSession(cards, [], { note: "/library/os/interview/b" });
    expect(p.fresh.map((c) => c.id)).toEqual(["b1", "b2"]);
  });
  it("shows the same intervals as the backend rules", () => {
    expect([nextInterval(undefined, "AGAIN"), nextInterval(undefined, "HARD"), nextInterval(undefined, "GOOD"), nextInterval(undefined, "EASY")]).toEqual([1, 1, 2, 4]);
    expect(nextInterval(2, "GOOD")).toBe(4); expect(nextInterval(4, "EASY")).toBe(12); expect(nextInterval(170, "EASY")).toBe(180);
    expect([days(1), days(9), days(90)]).toEqual(["1 day", "9 days", "3 months"]);
  });
});
