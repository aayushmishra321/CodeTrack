// Builds the Study Library (subjects -> sections -> notes) from local clones of the source repositories.
//
//   node scripts/sync-study-library.mjs <folder that contains the cloned repos>
//
// Reads:   <folder>/CS-Fundamentals, CS-Fundamentals-Interview, system-design-primer,
//          awesome-low-level-design, awesome-system-design-resources
//          + content/system-design/ (the existing Alex Xu chapter notes, synced by sync-system-design-notes.mjs)
// Writes:  content/library/<subject>/<section>/<slug>.md   one normalised Markdown file per note
//          content/library/manifest.json                    subjects, sections, groups, notes, sources
//          content/library/licenses/<source>.txt            the licence text of every bundled source
//          public/library-index.json                        tiny search index for the library home page
//          public/notes/library/<source>/...                images used by the notes (rasters shrunk to WebP)
//
// Only sources whose licence allows redistribution with attribution are bundled (MIT, CC BY, GPL-3.0).
// Placement-Preparation and LastMinuteNotes carry no licence, and system-design / system-design-101 are
// CC BY-NC-ND (no adaptations), so they are NOT copied; the Sources page links to the originals instead.
import GithubSlugger from "github-slugger";
import sharp from "sharp";
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { basename, dirname, extname, join, relative, resolve } from "node:path";

const reposDir = process.argv[2] && resolve(process.argv[2]);
if (!reposDir || !existsSync(reposDir)) { console.error("usage: node scripts/sync-study-library.mjs <folder with the cloned repos>"); process.exit(1); }
const root = resolve(import.meta.dirname, "..");
const OUT = join(root, "content", "library");
const IMG = join(root, "public", "notes", "library");
const OWN = join(root, "content", "system-design");

// ---------------------------------------------------------------- sources (attribution is shown under every note)
const SOURCES = {
  cs: { repo: "CS-Fundamentals", name: "CS Fundamentals", author: "Manish Kumar Sah", url: "https://github.com/manishkumar8312/CS-Fundamentals", license: "MIT", licenseUrl: "https://opensource.org/license/mit", licenseFile: "LICENSE", copyright: "Copyright (c) 2026 Manish Kumar Sah" },
  csi: { repo: "CS-Fundamentals-Interview", name: "CS Fundamentals Interview Questions & Answers", author: "Jayraj", url: "https://github.com/JayrajSinh16/CS-Fundamentals-Interview", license: "MIT", licenseUrl: "https://opensource.org/license/mit", licenseFile: "LICENSE", copyright: "Copyright (c) 2025 Jayraj" },
  primer: { repo: "system-design-primer", name: "The System Design Primer", author: "Donne Martin", url: "https://github.com/donnemartin/system-design-primer", license: "CC BY 4.0", licenseUrl: "https://creativecommons.org/licenses/by/4.0/", licenseFile: "LICENSE.txt", copyright: "Copyright 2017 Donne Martin" },
  lld: { repo: "awesome-low-level-design", name: "Awesome Low-Level Design", author: "Ashish Pratap Singh (AlgoMaster)", url: "https://github.com/ashishps1/awesome-low-level-design", license: "GPL-3.0", licenseUrl: "https://www.gnu.org/licenses/gpl-3.0.html", licenseFile: "LICENSE", copyright: "Ashish Pratap Singh" },
  res: { repo: "awesome-system-design-resources", name: "Awesome System Design Resources", author: "Ashish Pratap Singh (AlgoMaster)", url: "https://github.com/ashishps1/awesome-system-design-resources", license: "GPL-3.0", licenseUrl: "https://www.gnu.org/licenses/gpl-3.0.html", licenseFile: "LICENSE", copyright: "Ashish Pratap Singh" },
  own: { repo: null, name: "System design notes (CodeTrack)", author: "aayushmishra321", url: "https://github.com/aayushmishra321/system-design-notes", license: "Own notes", licenseUrl: null, licenseFile: null, copyright: "Summaries of Alex Xu's System Design Interview books; diagrams belong to the book's authors" },
};
// Sources that exist as forks but are deliberately not bundled, with the reason shown on the Sources page.
const NOT_BUNDLED = [
  { name: "Placement-Preparation", author: "BenGJ10", url: "https://github.com/BenGJ10/Placement-Preparation", why: "No licence file, so redistribution is not permitted." },
  { name: "LastMinuteNotes", author: "anxkhn", url: "https://github.com/anxkhn/LastMinuteNotes", why: "No licence file, so redistribution is not permitted." },
  { name: "system-design", author: "Karan Pratap Singh", url: "https://github.com/karanpratapsingh/system-design", why: "CC BY-NC-ND 4.0 forbids republishing adapted copies." },
  { name: "system-design-101", author: "ByteByteGo", url: "https://github.com/ByteByteGoHq/system-design-101", why: "CC BY-NC-ND 4.0 forbids republishing adapted copies." },
];
const repoPath = (id) => join(reposDir, SOURCES[id].repo);
for (const id of Object.keys(SOURCES)) if (SOURCES[id].repo && !existsSync(repoPath(id))) { console.error(`missing clone: ${repoPath(id)}`); process.exit(1); }

// ---------------------------------------------------------------- subjects and sections (order = order on screen)
const SUBJECTS = [
  { slug: "system-design", title: "System Design", icon: "network", blurb: "Scalability, caching, databases and messaging, then 50+ worked case studies from URL shorteners to stock exchanges.",
    sections: [["fundamentals", "Core concepts", "The Primer's building blocks: CAP, load balancers, caches, queues, REST vs RPC."], ["building-blocks", "Building blocks & patterns", "Interview-ready notes on every component and distributed-systems pattern."], ["case-studies", "Case studies", "Full designs: Alex Xu's 28 chapters, the Primer's solutions and real platforms."], ["resources", "Further reading", "Curated papers, blogs, engineering write-ups and company architectures."]] },
  { slug: "os", title: "Operating Systems", icon: "cpu", blurb: "Processes, scheduling, synchronisation, deadlocks, memory, file systems and I/O.",
    sections: [["textbook", "Textbook chapters", "Thirteen chapters from boot to distributed operating systems."], ["interview", "Interview Q&A", "Short topic pages that end with interview questions and model answers."]] },
  { slug: "cn", title: "Computer Networks", icon: "wifi", blurb: "OSI and TCP/IP layers, routing, TCP, DNS, HTTP, security and numericals.",
    sections: [["textbook", "Textbook chapters", "Layer by layer, plus congestion control, wireless and numerical practice."], ["interview", "Interview Q&A", "Protocols, devices and troubleshooting with interview questions."]] },
  { slug: "dbms", title: "DBMS & SQL", icon: "database", blurb: "Relational model, SQL, normalisation, transactions, concurrency, recovery and indexing.",
    sections: [["textbook", "Textbook chapters", "From the relational model and algebra to recovery and storage."], ["interview", "Interview Q&A", "SQL essentials, indexing, transactions and advanced topics."]] },
  { slug: "oop", title: "Object-Oriented Programming", icon: "boxes", blurb: "Pillars of OOP, inheritance, polymorphism, exceptions, collections and C++/Java specifics.",
    sections: [["textbook", "Textbook chapters (C++)", "Classes to templates, STL, design patterns and best practices in C++."], ["interview", "Interview Q&A (Java)", "The four pillars, Java fundamentals, collections and advanced concepts."]] },
  { slug: "lld", title: "Low-Level Design", icon: "blocks", blurb: "OOP relationships and 33 object-oriented design problems with requirements and UML.",
    sections: [["concepts", "OOP concepts for design", "Classes, interfaces and the relationships between them (Java)."], ["problems", "Design problems", "Parking lot, ATM, elevator, Splitwise and more: requirements, UML and class design."]] },
  { slug: "dsa", title: "Data Structures & Algorithms", icon: "binary", blurb: "Arrays to graphs, recursion, sorting, hashing, dynamic programming and complexity analysis.",
    sections: [["textbook", "Textbook chapters", "Sixteen chapters from complexity basics to advanced topics."]] },
  { slug: "coa", title: "Computer Organization", icon: "microchip", blurb: "Von Neumann vs Harvard, caches, pipelining, addressing modes and performance.",
    sections: [["textbook", "Textbook chapters", "Computer systems and performance measurement."], ["interview", "Interview Q&A", "Cache, pipelining, interrupts, I/O and memory types."]] },
  { slug: "compiler", title: "Compiler Design", icon: "file-code", blurb: "Lexing, parsing, syntax-directed translation, optimisation and code generation.",
    sections: [["textbook", "Textbook chapters", "Twelve chapters including parsing algorithms and worked numericals."]] },
  { slug: "toc", title: "Theory of Computation", icon: "infinity", blurb: "Automata, regular and context-free languages, Turing machines and decidability.",
    sections: [["textbook", "Textbook chapters", "From finite automata to computational complexity."]] },
  { slug: "rest-api", title: "REST & API Design", icon: "plug", blurb: "HTTP, status codes, authentication, versioning, pagination, caching and real-time APIs.",
    sections: [["guide", "Interview guide", "48 topics from REST principles to webhooks and API monitoring."]] },
].map((s) => ({ ...s, sections: s.sections.map(([slug, title, blurb]) => ({ slug, title, blurb })) }));

// ---------------------------------------------------------------- small helpers
const norm = (p) => p.replace(/\\/g, "/").toLowerCase();
const slugify = (s) => s.normalize("NFKD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/&/g, " and ").replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "");
const stripEmoji = (s) => s.replace(/[\p{Extended_Pictographic}\u200d\ufe0f]/gu, "").replace(/\s+/g, " ").trim();
const noFront = (t) => t.replace(/\r\n/g, "\n").replace(/^\uFEFF/, "").replace(/^---\n[\s\S]*?\n---\n/, "");
const read = (f) => noFront(readFileSync(f, "utf8"));
const warn = [];
const bump = (m) => warn.push(m);

/** Applies fn to every line outside ``` fences, joined back into text. fn receives a multi-line chunk of prose. */
function outsideFences(md, fn) {
  const out = []; let buf = [], fenced = false;
  const flush = () => { if (buf.length) { out.push(fn(buf.join("\n"))); buf = []; } };
  for (const line of md.split("\n")) {
    if (/^\s*(```|~~~)/.test(line)) { flush(); out.push(line); fenced = !fenced; continue; }
    if (fenced) out.push(line); else buf.push(line);
  }
  flush();
  return out.join("\n");
}
/**
 * Mermaid is strict about unquoted labels: `A[Add to hash: (+,b,c)]` or `subgraph T[LL(1) Table]` fail to parse because of the parentheses.
 * Quote those labels (cylinder `[(..)]`, parallelogram `[/../]` and already-quoted labels are left alone).
 */
function fixMermaid(block) {
  if (!/^\s*(graph|flowchart)\b/.test(block)) return block;
  const quoted = [];   // park existing "..." labels so their contents (which may hold brackets) are never touched
  const parked = block.replace(/"[^"\n]*"/g, (m) => `\u0001${quoted.push(m) - 1}\u0001`);
  return parked
    .replace(/(\b[A-Za-z_][\w-]*)\[([^\[\]\n\u0001]*[()][^\[\]\n\u0001]*)\]/g, (m, id, label) => (/^[(/\\]/.test(label) && /[)/\\]$/.test(label) ? m : `${id}["${label}"]`))
    .replace(/(\b[A-Za-z_][\w-]*)\{([^{}\n\u0001]*[()][^{}\n\u0001]*)\}/g, (m, id, label) => `${id}{"${label}"}`)
    .replace(/\u0001(\d+)\u0001/g, (_, i) => quoted[Number(i)]);
}
/** The page header already shows the title, so the note body starts after its H1. */
function dropFirstH1(md) {
  const lines = md.split("\n"); let fenced = false;
  for (let i = 0; i < lines.length; i++) {
    if (/^\s*(```|~~~)/.test(lines[i])) fenced = !fenced;
    if (!fenced && /^#\s+\S/.test(lines[i])) { lines.splice(i, 1); break; }
    if (!fenced && /^##+\s/.test(lines[i])) break;
  }
  return lines.join("\n").replace(/^\s+/, "");
}
function firstH1(md) {
  let fenced = false;
  for (const line of md.split("\n")) {
    if (/^\s*(```|~~~)/.test(line)) fenced = !fenced;
    if (!fenced && /^#\s+\S/.test(line)) return line.replace(/^#\s+/, "").replace(/\s+#+\s*$/, "");
  }
  return null;
}
const cleanH1 = (h) => stripEmoji(h.replace(/\[([^\]]+)\]\([^)]*\)/g, "$1").replace(/[*_`]/g, ""));
function summarise(md) {
  let fenced = false;
  for (const raw of md.split("\n")) {
    const line = raw.trim();
    if (/^(```|~~~)/.test(line)) { fenced = !fenced; continue; }
    if (fenced || !line || /^(#|<|---|\||>|[-*+]\s|\d+[.)]\s|!\[|\[!|\$\$)/.test(line)) continue;
    const text = stripEmoji(line.replace(/^(Brief|Overview|Summary)\s*:\s*/i, "").replace(/\*\*|__|`|!\[[^\]]*\]\([^)]*\)|\[([^\]]+)\]\([^)]*\)/g, "$1")).trim();
    if (text.length < 25) continue;
    if (text.length <= 190) return text;
    const cut = text.slice(0, 190), stop = cut.lastIndexOf(". ");
    return stop > 80 ? cut.slice(0, stop + 1) : cut.slice(0, cut.lastIndexOf(" ")) + "…";
  }
  return "";
}
const minutesOf = (md) => Math.max(1, Math.round(md.replace(/```[\s\S]*?```/g, " ").split(/\s+/).length / 200));
function readme(dir) { for (const f of readdirSync(dir)) if (/^readme\.md$/i.test(f)) return join(dir, f); return null; }

// ---------------------------------------------------------------- 1. collect notes (no body processing yet)
/** note: { subject, section, group, source, src (absolute file, or null), body?, title?, number? } */
const notes = [];
const add = (n) => notes.push(n);

// ---- Textbook chapters from CS-Fundamentals: "Ch NN - Title.md"
const CS_DIRS = { os: "Operating System", cn: "Computer Network", dbms: "DBMS", oop: "Object Oriented Programing", dsa: "Data Structure and Algorithms", coa: "Computer Organization & Architecture", compiler: "Compiler Design", toc: "Theory Of Computation" };
for (const [subject, dir] of Object.entries(CS_DIRS)) {
  const base = join(repoPath("cs"), dir);
  const files = readdirSync(base).map((f) => [f, /^Ch\s*(\d+)\s*-\s*(.+)\.md$/i.exec(f)]).filter(([, m]) => m).sort((a, b) => Number(a[1][1]) - Number(b[1][1]));
  for (const [f, m] of files) add({ subject, section: "textbook", group: null, source: "cs", src: join(base, f), number: Number(m[1]), fallbackTitle: m[2].trim() });
}

// ---- Interview pages from CS-Fundamentals-Interview: ordered and grouped by each folder's README table of contents
const SKIP_HEADINGS = /^(how to use|interview tips|company|study|related|quick reference|key features|specialized|interview preparation|best practices|additional|contributing|license|practice|books|online|before|during|common interview|practical|code quality|performance considerations|week \d|for (operating|computer)|famous system)/i;
function tocOf(dir) {
  const hits = []; const seen = new Set(); const h = {};
  const text = read(join(dir, "README.md"));
  for (const line of text.split("\n")) {
    const hm = /^(#{2,4})\s+(.*)$/.exec(line);
    if (hm) { const lvl = hm[1].length; h[lvl] = stripEmoji(hm[2].replace(/\[([^\]]+)\]\([^)]*\)/g, "$1").replace(/\s*\(.*?\)\s*$/, "").replace(/[*_`]/g, "")); for (const k of Object.keys(h)) if (Number(k) > lvl) delete h[k]; continue; }
    for (const m of line.matchAll(/\[[^\]]+\]\((?:\.\/)?([A-Za-z0-9_-]+\.md)\)/g)) {
      const file = m[1];
      if (/^readme\.md$/i.test(file) || seen.has(file) || !existsSync(join(dir, file))) continue;
      const group = h[4] ?? h[3] ?? h[2] ?? null;
      if (group && SKIP_HEADINGS.test(group)) continue;
      seen.add(file); hits.push({ file, group, top: h[3] ?? null });
    }
  }
  return hits;
}
const CSI = [
  { dir: "CN", subject: "cn", section: "interview" },
  { dir: "DBMS", subject: "dbms", section: "interview" },
  { dir: "OOPS", subject: "oop", section: "interview" },
  { dir: "REST_API", subject: "rest-api", section: "guide" },
  { dir: "OS_COA", subject: "os", section: "interview" },
  { dir: "System_Design", subject: "system-design", section: "building-blocks" },
];
const SD_CASE = /^(instagram|linkedin|twitter|uber|whatsapp|youtube)-design|^web-crawler|^system-designs-README|^system-design-interview-questions|^interview-tips/;
const SD_CASE_GROUP = (f) => (/interview-questions|interview-tips/.test(f) ? "Interview preparation" : "Real-world platforms");
for (const { dir, subject, section } of CSI) {
  const base = join(repoPath("csi"), dir);
  const listed = tocOf(base); const listedSet = new Set(listed.map((x) => x.file));
  const extra = readdirSync(base).filter((f) => f.endsWith(".md") && !/^readme\.md$/i.test(f) && !listedSet.has(f)).sort().map((file) => ({ file, group: null, top: null, unlisted: true }));
  for (const x of [...listed, ...extra]) {
    let sub = subject, sec = section, group = x.group;
    if (dir === "OS_COA") { sub = /architecture/i.test(x.top ?? "") ? "coa" : "os"; if (x.unlisted) { sub = /cache|pipelin|addressing|endian|instruction|memory-types|risc|von-neumann|raid|io-techniques|interrupts/.test(x.file) ? "coa" : "os"; } }
    if (dir === "System_Design") {
      if (SD_CASE.test(x.file)) { sec = "case-studies"; group = SD_CASE_GROUP(x.file); }
      else if (x.unlisted) group = /^stream-/.test(x.file) ? "Stream processing" : "More topics";
    }
    if (!group) group = x.unlisted ? "More topics" : null;
    add({ subject: sub, section: sec, group, source: "csi", src: join(base, x.file), fallbackTitle: basename(x.file, ".md") });
  }
}

// ---- The System Design Primer: README split by topic, plus the worked solutions
const primerRoot = repoPath("primer");
const primerText = read(join(primerRoot, "README.md"));
const primerLines = primerText.split("\n");
const primerH2 = []; { let f = false; primerLines.forEach((l, i) => { if (/^```/.test(l)) f = !f; const m = !f && /^##\s+(.*)$/.exec(l); if (m) primerH2.push({ i, title: m[1].trim() }); }); }
function primerSection(title) { const k = primerH2.findIndex((x) => x.title === title); if (k < 0) { bump(`primer: section not found: ${title}`); return ""; } return primerLines.slice(primerH2[k].i + 1, (primerH2[k + 1]?.i ?? primerLines.length)).join("\n").trim(); }
function primerSub(title, parent) { const text = primerSection(parent); const ls = text.split("\n"); let f = false, start = -1, end = ls.length; for (let i = 0; i < ls.length; i++) { if (/^```/.test(ls[i])) f = !f; if (f) continue; const m = /^###\s+(.*)$/.exec(ls[i]); if (!m) continue; if (start >= 0) { end = i; break; } if (m[1].trim() === title) start = i + 1; } return start < 0 ? "" : ls.slice(start, end).join("\n").trim(); }
const PRIMER_TOPICS = [
  ["How to approach a system design interview question", "How to approach a system design interview", "Approach"],
  ["Performance vs scalability", null, "Principles"], ["Latency vs throughput", null, "Principles"], ["Availability vs consistency", "Availability vs consistency (CAP)", "Principles"],
  ["Consistency patterns", null, "Principles"], ["Availability patterns", null, "Principles"],
  ["Domain name system", "DNS", "Components"], ["Content delivery network", "CDN", "Components"], ["Load balancer", null, "Components"], ["Reverse proxy (web server)", "Reverse proxy", "Components"], ["Application layer", null, "Components"],
  ["Database", "Databases: SQL, NoSQL, replication, sharding", "Components"], ["Cache", "Caching", "Components"], ["Asynchronism", null, "Components"], ["Communication", "Communication: HTTP, TCP, UDP, RPC, REST", "Components"], ["Security", null, "Components"],
];
for (const [h2, title, group] of PRIMER_TOPICS) {
  const body = primerSection(h2); if (!body) continue;
  add({ subject: "system-design", section: "fundamentals", group, source: "primer", src: join(primerRoot, "README.md"), virtual: true, key: `primer:${h2}`, forcedTitle: title ?? h2.replace(/^./, (c) => c.toUpperCase()), body: body.replace(/^## .*$/m, "") });
}
{ const numbers = ["Powers of two table", "Latency numbers every programmer should know"].map((t) => primerSub(t, "Appendix")).filter(Boolean);
  add({ subject: "system-design", section: "fundamentals", group: "Approach", source: "primer", src: join(primerRoot, "README.md"), virtual: true, key: "primer:numbers", forcedTitle: "Numbers every engineer should know", summary: "Powers of two and the latency numbers every programmer should know, for back-of-the-envelope estimates.", body: `## Powers of two\n\n${numbers[0] ?? ""}\n\n## Latency numbers\n\n${numbers[1] ?? ""}` });
  const arch = ["Additional system design interview questions", "Real world architectures", "Company architectures", "Company engineering blogs"].map((t) => [t, primerSub(t, "Appendix")]).filter(([, b]) => b);
  add({ subject: "system-design", section: "resources", group: null, source: "primer", src: join(primerRoot, "README.md"), virtual: true, key: "primer:architectures", forcedTitle: "Real-world architectures & engineering blogs", body: arch.map(([t, b]) => `## ${t}\n\n${b}`).join("\n\n") }); }
for (const d of readdirSync(join(primerRoot, "solutions", "system_design")).sort()) {
  const f = join(primerRoot, "solutions", "system_design", d, "README.md");
  if (d !== "template" && existsSync(f)) add({ subject: "system-design", section: "case-studies", group: "System Design Primer solutions", source: "primer", src: f, fallbackTitle: d.replace(/_/g, " ") });
}

// ---- Awesome low-level design: OOP concept pages + 33 design problems
const lldRoot = repoPath("lld");
const LLD_CONCEPTS = [["classesandobjects", "OOP fundamentals"], ["interfaces", "OOP fundamentals"], ["encapsulation", "OOP fundamentals"], ["abstraction", "OOP fundamentals"], ["inheritance", "OOP fundamentals"], ["polymorphism", "OOP fundamentals"], ["association", "Class relationships"], ["aggregation", "Class relationships"], ["composition", "Class relationships"], ["AggregationVsComposition", "Class relationships"]];
for (const [d, group] of LLD_CONCEPTS) { const f = readme(join(lldRoot, "oop", "java", d)); if (f) add({ subject: "lld", section: "concepts", group, source: "lld", src: f, fallbackTitle: d }); else bump(`lld: no README in oop/java/${d}`); }
for (const f of readdirSync(join(lldRoot, "problems")).filter((x) => x.endsWith(".md")).sort()) add({ subject: "lld", section: "problems", group: null, source: "lld", src: join(lldRoot, "problems", f), fallbackTitle: basename(f, ".md").replace(/-/g, " "), lldProblem: basename(f, ".md") });

// ---- Awesome system-design resources: a curated link list
{ const t = read(join(repoPath("res"), "README.md")); const i = t.search(/^##\s/m);
  add({ subject: "system-design", section: "resources", group: null, source: "res", src: join(repoPath("res"), "README.md"), virtual: true, key: "res:readme", forcedTitle: "Curated system design resources", body: t.slice(i) }); }

// ---- The existing Alex Xu chapter notes (already synced into content/system-design)
const XU_GROUPS = [["Fundamentals", [1, 2, 3]], ["Core building blocks", [4, 5, 6, 7, 8]], ["Product systems", [9, 10, 11, 12, 13, 14, 15]], ["Location & maps", [16, 17, 18]], ["Data & infrastructure", [19, 20, 21, 24, 25]], ["Commerce & finance", [22, 23, 26, 27, 28]]];
if (existsSync(OWN)) {
  for (const f of readdirSync(OWN).filter((x) => /^\d{2}-.*\.md$/.test(x)).sort()) {
    const n = Number(f.slice(0, 2));
    add({ subject: "system-design", section: "case-studies", group: XU_GROUPS.find(([, ns]) => ns.includes(n))?.[0] ?? "More", source: "own", src: join(OWN, f), number: n, ownSlug: f.replace(/\.md$/, ""), legacyKey: f.replace(/\.md$/, "") });
  }
  if (existsSync(join(OWN, "_resources.md"))) add({ subject: "system-design", section: "resources", group: null, source: "own", src: join(OWN, "_resources.md"), virtual: false, forcedTitle: "Papers, blogs and docs (from the notes)", key: "own:resources" });
}

// ---------------------------------------------------------------- 2. titles, slugs, routes
const tidyTitle = (t) => t.replace(/^Chapter\s+\d+\s*[:.\-–]\s*/i, "").replace(/^Designing\s+(?:an?\s+|the\s+)?/i, "").replace(/^Design(?:ing)?\s+(?:an?\s+|the\s+)?/i, "").replace(/^./, (c) => c.toUpperCase()).trim();
const slugsIn = new Map();
for (const n of notes) {
  n.body ??= read(n.src);
  if (n.forcedTitle) n.title = n.forcedTitle;
  else { const h = firstH1(n.body); n.title = tidyTitle(h ? cleanH1(h) : n.fallbackTitle) }
  const bucket = `${n.subject}/${n.section}`; const used = slugsIn.get(bucket) ?? new Set(); slugsIn.set(bucket, used);
  let slug = n.ownSlug ?? slugify(n.number ? `${String(n.number).padStart(2, "0")}-${n.title}` : n.title) ?? "note";
  if (!slug) slug = "note";
  for (let k = 2; used.has(slug); k++) slug = `${slugify(n.title)}-${k}`;
  used.add(slug); n.slug = slug;
  n.route = `/library/${n.subject}/${n.section}/${n.slug}`;
}
const routeByFile = new Map();
for (const n of notes) if (!n.virtual) routeByFile.set(norm(n.src), n.route);
// README.md of each interview folder -> its subject page
const SUBJECT_OF_DIR = { CN: "cn", DBMS: "dbms", OOPS: "oop", REST_API: "rest-api", OS_COA: "os", System_Design: "system-design" };
for (const [d, s] of Object.entries(SUBJECT_OF_DIR)) routeByFile.set(norm(join(repoPath("csi"), d, "README.md")), `/library/${s}`);
// Primer anchors (the README was split into pages, so in-page links must point at the page that now holds the heading)
const primerAnchor = new Map();
for (const n of notes.filter((x) => x.key?.startsWith("primer:"))) { const sl = new GithubSlugger(); for (const l of n.body.split("\n")) { const m = /^#{2,4}\s+(.*)$/.exec(l); if (m) { const id = sl.slug(m[1].replace(/[`*_]/g, "").replace(/\[([^\]]+)\]\([^)]*\)/g, "$1")); if (!primerAnchor.has(id)) primerAnchor.set(id, `${n.route}#${id}`); } } }
{ const t = primerH2.map((h) => [slugify(h.title), h.title]); for (const [id, title] of t) { const hit = notes.find((n) => n.key === `primer:${title}`); if (hit) primerAnchor.set(id, hit.route); } }

// ---------------------------------------------------------------- 3. body processing: images, links
rmSync(OUT, { recursive: true, force: true }); rmSync(IMG, { recursive: true, force: true });
mkdirSync(OUT, { recursive: true }); mkdirSync(IMG, { recursive: true });
const IMAGE_ALIAS = { "trafficsignalsystem-class-diagram.png": "trafficcontrolsystem-class-diagram.png" };
const imageCache = new Map(); let imageCount = 0, imageBytes = 0;
async function copyImage(abs, source) {
  const key = norm(abs); if (imageCache.has(key)) return imageCache.get(key);
  const rel = relative(repoRoot(source), abs).replace(/\\/g, "/");
  const ext = extname(abs).toLowerCase();
  const raster = [".png", ".jpg", ".jpeg", ".webp"].includes(ext);
  const name = slugify(rel.replace(/\.[^.]+$/, "")) + (raster ? ".webp" : ext);
  const dest = join(IMG, source, name); mkdirSync(dirname(dest), { recursive: true });
  try {
    // Diagrams are line art with small text: keep them lossless and (almost) full size so the labels stay sharp. Photos get lossy WebP.
    if (raster) await sharp(abs).resize({ width: 2600, withoutEnlargement: true }).webp(ext === ".png" ? { lossless: true, effort: 5 } : { quality: 84, effort: 5 }).toFile(dest);
    else copyFileSync(abs, dest);
  } catch (e) { bump(`image failed ${rel}: ${e.message}`); imageCache.set(key, null); return null; }
  imageBytes += statSync(dest).size; imageCount++;
  const url = `/notes/library/${source}/${name}`; imageCache.set(key, url); return url;
}
function repoRoot(source) { return source === "own" ? OWN : repoPath(source); }
async function resolveImage(src, note) {
  let s = src.trim();
  if (/^data:/.test(s)) return s;
  if (/^https?:\/\//i.test(s)) { if (/shields\.io|badge|githubusercontent\.com\/.*\/(actions|workflows)/i.test(s)) return null; return s.replace(/^http:\/\//i, "https://"); }
  s = decodeURI(s.split(/[?#]/)[0]);
  if (note.source === "own") { const file = s.split(/images\/+/).pop(); return `/notes/system-design/${note.ownSlug}/images/${file}`; }
  const base = s.startsWith("/") ? repoRoot(note.source) : dirname(note.src);
  let abs = resolve(base, s.replace(/^\/+/, ""));
  if (!existsSync(abs) && IMAGE_ALIAS[basename(abs)]) abs = join(dirname(abs), IMAGE_ALIAS[basename(abs)]); // upstream typo: the file was renamed but the link was not
  if (!existsSync(abs) || !statSync(abs).isFile()) { bump(`missing image: ${note.source} ${relative(repoRoot(note.source), note.src)} -> ${src}`); return null; }
  return copyImage(abs, note.source);
}
function ghUrl(note, abs) { const rel = relative(repoRoot(note.source), abs).replace(/\\/g, "/"); const dir = existsSync(abs) && statSync(abs).isDirectory(); return `${SOURCES[note.source].url}/${dir ? "tree" : "blob"}/HEAD/${rel.split("/").map(encodeURIComponent).join("/")}`; }

async function processBody(note) {
  let md = note.body;
  // Per-source cleanups before the generic rewrite.
  if (note.source === "primer" && note.key) md = outsideFences(md, (t) => t.replace(/^(#{3,4})\s/gm, (m, h) => `${h.slice(1)} `)); // promote: the topic itself is the H1
  if (note.lldProblem) md = md.replace(/\n##\s+Implementations[\s\S]*?(?=\n##\s|$)/, "\n") + `\n\n## Source code\n\nJava, Python, C++, C# and Go implementations are in the [original repository](${SOURCES.lld.url}/tree/HEAD/solutions).\n`;
  if (note.key?.startsWith("res:")) md = md.replace(/<p align="center">[\s\S]*?<\/p>/g, "");
  if (note.key && !/^#\s/m.test(md)) md = `# ${note.title}\n\n${md.trim()}\n`;
  // Collect async replacements (images) first, then apply.
  const imgJobs = [];
  md = outsideFences(md, (chunk) => {
    chunk = chunk.replace(/!\[([^\]]*)\]\(\s*<?([^)\s>]+)>?(?:\s+"[^"]*")?\s*\)/g, (m, alt, src) => { const id = imgJobs.length; imgJobs.push({ src, alt, kind: "md" }); return `\u0000IMG${id}\u0000`; });
    chunk = chunk.replace(/<img\b([^>]*?)\bsrc=["']([^"']+)["']([^>]*)>/gi, (m, a, src, b) => { const id = imgJobs.length; imgJobs.push({ src, attrs: `${a} ${b}`, kind: "html" }); return `\u0000IMG${id}\u0000`; });
    return chunk;
  });
  const results = [];
  for (const j of imgJobs) results.push(await resolveImage(j.src, note));
  md = md.replace(/\u0000IMG(\d+)\u0000/g, (_, i) => {
    const j = imgJobs[Number(i)], url = results[Number(i)]; if (!url) return "";
    if (j.kind === "md") return `![${j.alt}](${url})`;
    const alt = /alt=["']([^"']*)["']/i.exec(j.attrs)?.[1] ?? ""; const w = /width=["']?(\d+)/i.exec(j.attrs)?.[1];
    return `<img src="${url}" alt="${alt}"${w ? ` width="${w}"` : ""} />`;
  });
  // Links
  md = outsideFences(md, (chunk) => chunk.replace(/(?<!!)\[((?:[^\[\]]|\[[^\]]*\])*)\]\(\s*<?([^)\s>]+)>?(\s+"[^"]*")?\s*\)/g, (m, text, href) => {
    if (/^(https?:|mailto:|tel:)/i.test(href)) return m.replace(/\]\(\s*<?http:\/\/(?=i\.imgur|imgur)/i, "](https://");
    if (href.startsWith("#")) {
      if (note.source !== "primer" || !note.key) return m;
      const hit = primerAnchor.get(href.slice(1)); return hit ? `[${text}](${hit})` : text;
    }
    const [pathPart, hash] = decodeURI(href).split("#");
    const abs = resolve(dirname(note.src), pathPart);
    const route = routeByFile.get(norm(abs));
    if (route) return `[${text}](${route}${hash ? `#${hash}` : ""})`;
    if (existsSync(abs)) return `[${text}](${ghUrl(note, abs)})`;
    return text;
  }));
  md = md.replace(/```mermaid\n([\s\S]*?)```/g, (m, b) => "```mermaid\n" + fixMermaid(b) + "```");
  // Cosmetic: emoji-heavy decorative lines and nav links back to the README
  md = md.replace(/^\s*\[?←?\s*Back to (README|Index|Top)[^\n]*$/gim, "").replace(/\n{4,}/g, "\n\n\n").trim() + "\n";
  note.math = /\$\$|\$[^$\n]*\\[a-zA-Z]+[^$\n]*\$/.test(outsideFences(md, (t) => t));   // LaTeX: only these notes get the maths renderer, so "$5 and $10" elsewhere stays plain text
  note.out = dropFirstH1(md);
}
for (const n of notes) await processBody(n);

// ---------------------------------------------------------------- 4. write notes, manifest, index
const sectionNotes = new Map(); // subject/section -> notes (in collection order)
for (const n of notes) { const k = `${n.subject}/${n.section}`; if (!sectionNotes.has(k)) sectionNotes.set(k, []); sectionNotes.get(k).push(n); }
const manifest = { sources: {}, notBundled: NOT_BUNDLED, subjects: [] };
const used = new Set(notes.map((n) => n.source));
for (const id of Object.keys(SOURCES)) { if (!used.has(id)) continue; const s = { ...SOURCES[id] }; delete s.repo; manifest.sources[id] = { id, ...s }; }
const GROUP_ORDER = {
  "system-design/case-studies": ["Fundamentals", "Core building blocks", "Product systems", "Location & maps", "Data & infrastructure", "Commerce & finance", "System Design Primer solutions", "Real-world platforms", "Interview preparation"],
  "system-design/building-blocks": ["System Design Fundamentals", "System Architecture Components", "Database Design", "Caching", "Data Storage & Processing", "Communication Patterns", "Microservices & Distributed Systems", "Security & Monitoring", "Stream processing", "More topics"],
};
const search = []; let noteCount = 0;
for (const s of SUBJECTS) {
  const sub = { slug: s.slug, title: s.title, icon: s.icon, blurb: s.blurb, sections: [] };
  for (const sec of s.sections) {
    const list = sectionNotes.get(`${s.slug}/${sec.slug}`) ?? [];
    if (!list.length) continue;
    // Keep group order of first appearance, but keep un-grouped notes together at the start.
    const order = GROUP_ORDER[`${s.slug}/${sec.slug}`];
    if (order) list.sort((a, b) => { const i = order.indexOf(a.group), j = order.indexOf(b.group); return (i < 0 ? 99 : i) - (j < 0 ? 99 : j); }); // stable: keeps README order inside a group
    const items = [];
    for (const n of list) {
      const dir = join(OUT, s.slug, sec.slug); mkdirSync(dir, { recursive: true });
      writeFileSync(join(dir, `${n.slug}.md`), n.out);
      const summary = n.summary ?? summarise(n.out);
      const origin = n.virtual ? SOURCES[n.source].url : n.source === "own" ? SOURCES.own.url : `${SOURCES[n.source].url}/blob/HEAD/${relative(repoRoot(n.source), n.src).replace(/\\/g, "/").split("/").map(encodeURIComponent).join("/")}`;
      const item = { slug: n.slug, title: n.title, ...(n.group ? { group: n.group } : {}), ...(n.number ? { number: n.number } : {}), summary, minutes: minutesOf(n.out), source: n.source, origin, ...(n.legacyKey ? { legacyKey: n.legacyKey } : {}), ...(n.math ? { math: true } : {}) };
      items.push(item); noteCount++;
      search.push({ t: n.title, s: s.slug, c: sec.slug, g: n.group ?? "", u: n.route, d: summary.slice(0, 110) });
    }
    sub.sections.push({ ...sec, notes: items });
  }
  manifest.subjects.push(sub);
}
writeFileSync(join(OUT, "manifest.json"), JSON.stringify(manifest, null, 1) + "\n");
writeFileSync(join(root, "public", "library-index.json"), JSON.stringify(search));
mkdirSync(join(OUT, "licenses"), { recursive: true });
for (const id of used) { const s = SOURCES[id]; if (!s.licenseFile) continue; copyFileSync(join(repoPath(id), s.licenseFile), join(OUT, "licenses", `${id}.txt`)); }

// ---------------------------------------------------------------- report
console.log(`\n${noteCount} notes, ${imageCount} images (${(imageBytes / 1048576).toFixed(1)} MB)\n`);
for (const s of manifest.subjects) for (const sec of s.sections) { const groups = [...new Set(sec.notes.map((x) => x.group ?? "-"))]; console.log(`${s.slug.padEnd(14)} ${sec.slug.padEnd(16)} ${String(sec.notes.length).padStart(3)} notes  groups: ${groups.join(" | ")}`); }
if (warn.length) { console.log(`\n${warn.length} warnings:`); for (const w of [...new Set(warn)].slice(0, 60)) console.log(" -", w); }
