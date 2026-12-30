import { describe, expect, it } from "vitest";
import { qs } from "@/lib/api";
import { hueOf, titleCase } from "@/lib/utils";

describe("qs", () => {
  it("repeats array keys and drops empty values", () => {
    expect(qs({ difficulty: ["EASY", "HARD"], q: "", page: 0, bookmarked: false, topic: undefined, desc: true })).toBe("?difficulty=EASY&difficulty=HARD&page=0&desc=true");
  });
  it("encodes special characters", () => { expect(qs({ q: "a&b c" })).toBe("?q=a%26b+c"); });
  it("returns an empty string when nothing is set", () => { expect(qs({})).toBe(""); expect(qs()).toBe(""); });
});

describe("utils", () => {
  it("titleCase handles enum values", () => { expect(titleCase("NEEDS_REVISION")).toBe("Needs Revision"); expect(titleCase("EASY")).toBe("Easy"); });
  it("hueOf is stable and in range", () => { expect(hueOf("Google")).toBe(hueOf("Google")); expect(hueOf("Google")).toBeGreaterThanOrEqual(0); expect(hueOf("Google")).toBeLessThan(360); expect(hueOf("Google")).not.toBe(hueOf("Amazon")); });
});
