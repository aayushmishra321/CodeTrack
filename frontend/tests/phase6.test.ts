import { describe, expect, it } from "vitest";
import { KINDS } from "@/lib/phase6";
import { NAV } from "@/lib/nav";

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
