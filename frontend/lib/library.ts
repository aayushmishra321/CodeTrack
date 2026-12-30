import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import GithubSlugger from "github-slugger";

/** System-design notes, synced from the notes repo into content/system-design by scripts/sync-system-design-notes.mjs. Read at build time (pages are statically generated). */
const DIR = join(process.cwd(), "content", "system-design");

export type Heading = { id: string; text: string; level: 2 | 3 };
export type Chapter = { slug: string; number: number; title: string; group: string; summary: string; minutes: number; headings: Heading[] };

const GROUPS: [string, number[]][] = [
  ["Fundamentals", [1, 2, 3]],
  ["Core building blocks", [4, 5, 6, 7, 8]],
  ["Product systems", [9, 10, 11, 12, 13, 14, 15]],
  ["Location & maps", [16, 17, 18]],
  ["Data & infrastructure", [19, 20, 21, 24, 25]],
  ["Commerce & finance", [22, 23, 26, 27, 28]],
];
export const GROUP_ORDER = GROUPS.map(([g]) => g);
const groupOf = (n: number) => GROUPS.find(([, ns]) => ns.includes(n))?.[0] ?? "More";

/** `# Chapter 4: Design a Rate Limiter` -> `Rate Limiter`. */
function cleanTitle(h1: string) {
  const t = h1.replace(/^#\s*/, "").replace(/^Chapter\s+\d+\s*:\s*/i, "").trim();
  return t.replace(/^Design(?:ing)?\s+(?:a|an|the)?\s*/i, "").replace(/^./, (c) => c.toUpperCase());
}

function headings(md: string): Heading[] {
  const slugger = new GithubSlugger();
  const out: Heading[] = [];
  let fenced = false;
  for (const line of md.split("\n")) {
    if (/^```/.test(line)) { fenced = !fenced; continue; }
    if (fenced) continue;
    const m = /^(#{1,3})\s+(.*?)\s*#*$/.exec(line);
    if (!m) continue;
    const text = m[2].replace(/[`*_]/g, "");
    const id = slugger.slug(text);             // same algorithm rehype-slug uses, so TOC links match the rendered ids
    if (m[1].length > 1) out.push({ id, text, level: m[1].length as 2 | 3 });
  }
  return out;
}

function summary(md: string) {
  const body = md.split("\n").filter((l) => !l.startsWith("#") && !l.startsWith("<") && !l.startsWith("---") && l.trim());
  const first = body.find((l) => !/^\s*[-*>|\d]/.test(l)) ?? "";
  const text = first.replace(/\*\*|`|\[|\]\([^)]*\)/g, "").trim();
  if (text.length <= 190) return text;
  const cut = text.slice(0, 190);
  const stop = cut.lastIndexOf(". ");
  return stop > 80 ? cut.slice(0, stop + 1) : cut.slice(0, cut.lastIndexOf(" ")) + "…";
}

function load(file: string): { chapter: Chapter; body: string } {
  const slug = file.replace(/\.md$/, "");
  const body = readFileSync(join(DIR, file), "utf8");
  const number = Number(slug.slice(0, 2));
  const h1 = body.split("\n").find((l) => /^#\s/.test(l)) ?? slug;
  return {
    body,
    chapter: { slug, number, title: cleanTitle(h1), group: groupOf(number), summary: summary(body), minutes: Math.max(1, Math.round(body.split(/\s+/).length / 200)), headings: headings(body) },
  };
}

export function getChapters(): Chapter[] {
  return readdirSync(DIR).filter((f) => /^\d{2}-.*\.md$/.test(f)).sort().map((f) => load(f).chapter);
}

export function getChapter(slug: string): { chapter: Chapter; body: string } | null {
  if (!/^\d{2}-[a-z0-9-]+$/.test(slug)) return null;
  try { return load(`${slug}.md`); } catch { return null; }
}

export function getResources(): string {
  try { return readFileSync(join(DIR, "_resources.md"), "utf8"); } catch { return ""; }
}
