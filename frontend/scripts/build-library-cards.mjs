// Extracts the "Interview Questions" Q&A pairs from the Study Library notes into flashcards for spaced-repetition quizzes.
//
//   node scripts/build-library-cards.mjs
//
// Reads  frontend/content/library (manifest.json + notes)
// Writes frontend/public/library-cards/<subject>.json   { notes: { href: title }, cards: [[id, href, question, answer], ...] }
//        frontend/public/library-cards/index.json       { subjects: [{ slug, title, cards }], total }
//
// A card id is a hash of the note address and the question, so a learner's schedule survives edits to the answer text
// (and is simply ignored if a question is removed). Run it after sync-study-library.mjs. Deterministic output.
import { createHash } from "node:crypto";
import { mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";

const root = resolve(import.meta.dirname, "..");
const lib = join(root, "content", "library");
const outDir = join(root, "public", "library-cards");
const manifest = JSON.parse(readFileSync(join(lib, "manifest.json"), "utf8"));

const SECTION = /^##\s+(?:[^\w\s]+\s*)?(?:common\s+)?interview\s+questions(?:\s*(?:&|and)\s*answers)?\s*$/i;
const MAX_ANSWER = 1800;

/** Text of every "## ... Interview Questions" section (up to the next "##" heading, ignoring # lines inside code fences). */
function sections(body) {
  const out = []; let cur = null, fenced = false;
  for (const line of body.split("\n")) {
    if (/^```/.test(line)) fenced = !fenced;
    if (!fenced && /^##\s/.test(line) && !/^###/.test(line)) { if (cur) out.push(cur); cur = SECTION.test(line.trim()) ? [] : null; continue; }
    if (cur) cur.push(line);
  }
  if (cur) out.push(cur);
  return out;
}

const strip = (s) => s.replace(/\*\*/g, "").replace(/^["“]|["”]$/g, "").replace(/\s+/g, " ").trim();
const dropAnswerLabel = (s) => s.replace(/^\s*\*\*A(?:nswer)?\s*[:：]?\s*\*\*\s*[:：]?\s*/i, "").replace(/^\s*A(?:nswer)?\s*:\s*/i, "");

/** Both formats used in the notes: "### Q1: question" + "**Answer:** ..." and "1. **Q: question**" + "**A:** ...". */
function pairs(lines) {
  const items = []; let cur = null, fenced = false;
  const start = (q) => { if (cur) items.push(cur); cur = { q, a: [] }; };
  for (const line of lines) {
    if (/^```/.test(line)) fenced = !fenced;
    let m;
    if (!fenced && (m = /^###\s+Q\s*\d*\s*[:.)]\s*(.+)$/.exec(line))) { start(strip(m[1])); continue; }
    if (!fenced && (m = /^\d+\.\s+\*\*Q\s*\d*\s*[:.)]\s*(.+?)\*\*\s*$/.exec(line))) { start(strip(m[1])); continue; }
    if (!fenced && /^#{1,3}\s/.test(line)) { if (cur) items.push(cur); cur = null; continue; }
    if (cur) cur.a.push(line.replace(/^ {2,3}(?=\S)/, ""));
  }
  if (cur) items.push(cur);
  return items.map(({ q, a }) => {
    let ans = dropAnswerLabel(a.join("\n").trim()).trim();
    ans = ans.replace(/\n{3,}/g, "\n\n").replace(/^---+\s*$/gm, "").trim();
    return { q, a: ans };
  }).filter((c) => c.q.length >= 8 && c.a.length >= 40 && c.a.length <= MAX_ANSWER);
}

rmSync(outDir, { recursive: true, force: true }); mkdirSync(outDir, { recursive: true });
const index = []; let total = 0, withCards = 0; const seen = new Set();
for (const s of manifest.subjects) {
  const notes = {}, cards = [];
  for (const sec of s.sections) for (const n of sec.notes) {
    const href = `/library/${s.slug}/${sec.slug}/${n.slug}`;
    let body; try { body = readFileSync(join(lib, s.slug, sec.slug, `${n.slug}.md`), "utf8"); } catch { continue; }
    let added = 0;
    for (const sect of sections(body)) for (const c of pairs(sect)) {
      const id = createHash("sha1").update(href + "|" + c.q.toLowerCase()).digest("hex").slice(0, 12);
      if (seen.has(id)) continue; seen.add(id);
      cards.push([id, href, c.q, c.a]); added++;
    }
    if (added) { notes[href] = n.title; withCards++; }
  }
  if (!cards.length) continue;
  writeFileSync(join(outDir, `${s.slug}.json`), JSON.stringify({ notes, cards }));
  index.push({ slug: s.slug, title: s.title, cards: cards.length }); total += cards.length;
}
writeFileSync(join(outDir, "index.json"), JSON.stringify({ subjects: index, total }));
console.log(`${total} cards from ${withCards} notes in ${index.length} subjects ->`, index.map((i) => `${i.slug}:${i.cards}`).join(" "));
