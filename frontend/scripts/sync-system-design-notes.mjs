// Copies the system-design notes from a local clone of the notes repo into this app.
//   node scripts/sync-system-design-notes.mjs <path-to-clone>
// Markdown  -> content/system-design/<NN>-<slug>.md          (kept byte-identical to the repo, so re-syncing is a clean diff)
// Images    -> public/notes/system-design/<NN>-<slug>/images/
// Root Readme.md (the "Additional Resources" section) -> content/system-design/_resources.md
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import sharp from "sharp";   // already installed by Next.js; used to shrink the diagrams

const src = process.argv[2];
if (!src || !existsSync(src)) { console.error("usage: node scripts/sync-system-design-notes.mjs <path-to-notes-repo-clone>"); process.exit(1); }
const root = resolve(import.meta.dirname, "..");
const mdOut = join(root, "content", "system-design");
const imgOut = join(root, "public", "notes", "system-design");
rmSync(mdOut, { recursive: true, force: true }); rmSync(imgOut, { recursive: true, force: true });
mkdirSync(mdOut, { recursive: true }); mkdirSync(imgOut, { recursive: true });

let chapters = 0, images = 0;
for (const dir of readdirSync(src, { withFileTypes: true })) {
  const m = dir.isDirectory() && /^(\d{2})\.\s*(.+)$/.exec(dir.name);
  if (!m) continue;
  const slug = `${m[1]}-${m[2].trim().toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "")}`;
  const from = join(src, dir.name);
  const readme = readdirSync(from).find((f) => /^readme\.md$/i.test(f));
  if (!readme) { console.warn("no README in", dir.name); continue; }
  writeFileSync(join(mdOut, `${slug}.md`), readFileSync(join(from, readme)));
  chapters++;
  if (existsSync(join(from, "images"))) {
    mkdirSync(join(imgOut, slug, "images"), { recursive: true });
    for (const f of readdirSync(join(from, "images"))) {
      const dest = join(imgOut, slug, "images", f);
      if (/\.png$/i.test(f)) await sharp(join(from, "images", f)).resize({ width: 1400, withoutEnlargement: true }).png({ palette: true, quality: 90, compressionLevel: 9, effort: 8 }).toFile(dest);
      else cpSync(join(from, "images", f), dest);
      images++;
    }
  }
}
const top = readFileSync(join(src, "Readme.md"), "utf8");
const i = top.search(/^#\s*Additional?\s+Resources/im);
if (i >= 0) writeFileSync(join(mdOut, "_resources.md"), top.slice(i).replace(/^#\s*Additional?\s+Resources/im, "").trim() + "\n");
console.log(`synced ${chapters} chapters, ${images} images`);
