// Cuts every Study Library note into small, heading-aware chunks for the "Ask the library" AI.
//
//   node scripts/build-library-chunks.mjs
//
// Reads  frontend/content/library (manifest.json + notes)
// Writes backend/src/main/resources/library/chunks.json.gz   (the backend loads it lazily and searches it with BM25)
//
// Run it after sync-study-library.mjs. It is deterministic, so re-running without note changes gives a clean git diff.
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { gzipSync } from "node:zlib";

const root = resolve(import.meta.dirname, "..");
const lib = join(root, "content", "library");
const out = join(root, "..", "backend", "src", "main", "resources", "library", "chunks.json.gz");
const manifest = JSON.parse(readFileSync(join(lib, "manifest.json"), "utf8"));

const TARGET = 1100, MIN = 160, MAX_CODE = 700;

/** Plain text for the search index and the model: no images, HTML, link targets, diagrams or emphasis markers. */
function clean(md) {
  return md
    .replace(/```mermaid[\s\S]*?```/g, "")                                   // diagram source is noise for search and for the model
    .replace(/```[a-zA-Z+#-]*\n([\s\S]*?)```/g, (_m, code) => "\n[code]\n" + (code.length > MAX_CODE ? code.slice(0, MAX_CODE) + "\n…" : code) + "[/code]\n")
    .replace(/!\[[^\]]*\]\([^)]*\)/g, "")
    .replace(/<[^>]+>/g, " ")
    .replace(/\[([^\]]+)\]\([^)]*\)/g, "$1")
    .replace(/^\s*\|?[-:| ]{3,}\|?\s*$/gm, "")                                // table rule rows
    .replace(/\|/g, " ")
    .replace(/(\*\*|__)/g, "")
    .replace(/[ \t]+/g, " ")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

/** Splits one note into chunks that start at a heading boundary where possible. */
function chunkNote(body) {
  const lines = body.split("\n");
  const chunks = []; let h2 = "", h3 = "", buf = [], fenced = false, startHeading = "";
  const heading = () => [h2, h3].filter(Boolean).join(" › ");
  const flush = (force) => {
    const text = clean(buf.join("\n"));
    if (!text) { buf = []; return; }
    if (!force && text.length < MIN) return;                                 // too small: keep accumulating
    chunks.push([startHeading, text]); buf = []; startHeading = heading();
  };
  for (const line of lines) {
    if (/^\s*(```|~~~)/.test(line)) fenced = !fenced;
    const m = !fenced && /^(#{2,3})\s+(.*?)\s*#*$/.exec(line);
    if (m) {
      flush(false);
      if (m[1] === "##") { h2 = m[2].replace(/[`*_]/g, ""); h3 = ""; } else h3 = m[2].replace(/[`*_]/g, "");
      if (!buf.length) startHeading = heading();
    }
    buf.push(line);
    if (!fenced && line.trim() === "" && buf.join("\n").length >= TARGET) flush(false);
  }
  flush(true);
  return chunks.map(([h, t]) => [h.replace(/\s*\p{Extended_Pictographic}\ufe0f?\s*/gu, " ").trim(), t]);
}

const notes = [], chunks = [];
for (const s of manifest.subjects) for (const sec of s.sections) for (const n of sec.notes) {
  const file = join(lib, s.slug, sec.slug, `${n.slug}.md`);
  if (!existsSync(file)) continue;
  const idx = notes.push([`/library/${s.slug}/${sec.slug}/${n.slug}`, n.title, s.title, sec.title]) - 1;
  for (const [h, t] of chunkNote(readFileSync(file, "utf8"))) chunks.push([idx, h, t]);
}
mkdirSync(join(out, ".."), { recursive: true });
const json = JSON.stringify({ v: 1, notes, chunks });
writeFileSync(out, gzipSync(Buffer.from(json), { level: 9 }));
const kb = (n) => (n / 1024).toFixed(0) + " KB";
console.log(`${notes.length} notes -> ${chunks.length} chunks, ${kb(json.length)} raw, ${kb(gzipSync(Buffer.from(json)).length)} gzip -> ${out}`);
