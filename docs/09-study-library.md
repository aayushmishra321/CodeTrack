# Study Library: how the notes are organised and synced

The Study Library (`/library`) holds **420 notes in 11 subjects**. Every page is static (read from
`frontend/content/library` at build time), so it needs no backend and no database.

```
Subject            Sections                                         Notes
System Design      Core concepts · Building blocks · Case studies    121
                   · Further reading
Operating Systems  Textbook chapters · Interview Q&A                  30
Computer Networks  Textbook chapters · Interview Q&A                  47
DBMS & SQL         Textbook chapters · Interview Q&A                  33
OOP                Textbook (C++) · Interview Q&A (Java)              45
Low-Level Design   OOP concepts · 33 design problems                  43
DSA                Textbook chapters                                  16
Computer Org.      Textbook chapters · Interview Q&A                  14
Compiler Design   Textbook chapters                                  12
Theory of Comp.    Textbook chapters                                  12
REST & API Design  Interview guide                                    47
```

URLs: `/library` → `/library/<subject>` → `/library/<subject>/<section>/<note>`; `/library/sources` lists every source and licence.

## Where the notes come from

| Source (upstream author) | Licence | Used for |
|---|---|---|
| CS-Fundamentals (Manish Kumar Sah) | MIT | textbook chapters for OS, CN, DBMS, OOP (C++), DSA, COA, Compiler Design, TOC |
| CS-Fundamentals-Interview (Jayraj) | MIT | Interview Q&A pages (OS, CN, DBMS, OOP, COA), REST API guide, system-design building blocks and platform designs |
| system-design-primer (Donne Martin) | CC BY 4.0 | core concepts (the README split by topic) and 8 worked solutions |
| awesome-low-level-design (Ashish Pratap Singh) | GPL-3.0 | OOP concept pages and 33 LLD problems |
| awesome-system-design-resources (Ashish Pratap Singh) | GPL-3.0 | curated resource list |
| aayushmishra321/system-design-notes | own | 28 chapter summaries of *System Design Interview* (Alex Xu) |

**Not bundled, on purpose.** `Placement-Preparation` and `LastMinuteNotes` have no licence file (so nobody may
republish them), and `system-design` (Karan Pratap Singh) and `system-design-101` (ByteByteGo) are CC BY-NC-ND, which forbids
republishing adapted copies. The Sources page links to the originals instead. If you get the authors' written permission, add a
section for them in `scripts/sync-study-library.mjs` and re-run it.

Each note ends with its source, author, licence and a link to the original file. Full licence texts are copied to
`frontend/content/library/licenses/`.

## How the structure was decided

* **Textbook chapters** (CS-Fundamentals) keep their chapter numbers and order.
* **Interview pages** (CS-Fundamentals-Interview) are grouped and ordered exactly as each folder's README table of contents
  (for example Process Management → Synchronization → Memory → File Systems). Pages missing from a README go to *More topics*
  (or *Stream processing*). The shared `OS_COA` folder is split into **Operating Systems** and **Computer Organization**.
* **The Primer's README** is one long page, so it is split by `##` section into 17 short notes. In-page links such as
  `#cap-theorem` are re-pointed at the note that now holds the heading.
* Overlap between repos (e.g. OS in four repos) is kept apart by section: textbook vs interview Q&A vs case studies.

## Re-syncing

```bash
# clone (or git pull) the source repos side by side in one folder, then:
node frontend/scripts/sync-system-design-notes.mjs <clone of system-design-notes>   # only if those chapters changed
node frontend/scripts/sync-study-library.mjs <folder containing the clones>
```

The script rewrites `frontend/content/library/` (Markdown + `manifest.json`), `frontend/public/library-index.json` (search)
and `frontend/public/notes/library/` (images, rasters shrunk to WebP). It fixes relative image and note links, turns links to
files that are not notes into GitHub links, removes badges, and flags the few notes that contain LaTeX. It prints a report of
anything it could not resolve (missing images and so on).

## What the pages support

* **Diagrams**: ```` ```mermaid ```` blocks (about 150 notes) render as SVG in the browser; the Mermaid library is only downloaded on pages that contain one.
* **Maths**: KaTeX for the 9 notes that use LaTeX (`$...$`); other notes keep `$` as plain text.
* **Search**: one box on `/library` searches every note title, topic and summary (a ~100 KB index is fetched on first keystroke); each subject page has its own filter.
* **Progress**: "Mark as read" is stored per browser (localStorage); the 28 original chapters keep their old keys, so earlier progress survives. Old `/library/05-...` URLs redirect.

## Ask the library (AI)

`/library/ask` answers questions from the notes only (retrieval-augmented generation, nothing stored).

1. `node frontend/scripts/build-library-chunks.mjs` (run after the sync script) cuts the notes into ~6,500 heading-aware chunks and writes `backend/src/main/resources/library/chunks.json.gz` (about 1.2 MB).
2. The backend loads that file lazily and ranks chunks with an in-memory BM25 index (title and heading boosts, light stemming, English and Hinglish stop-words, at most 2 chunks per note, optional focus on one note via "Ask AI about this note").
3. The best 6 chunks are sent to Gemini inside a per-request random delimiter, with an explicit `Reply language` line (English, Hinglish or Hindi). The model must cite `[n]`, decline non-CS questions and say when the library does not cover something; the page lists only the notes the answer cites.
4. **Hinglish**: questions written in Hinglish (Roman letters) or Devanagari are first rewritten into English search keywords (a second, cheap model call that costs no extra quota), and the answer comes back in Hinglish by default. The answer-language selector can force English, Hinglish or Hindi.

It reuses the AI mentor's setup: `GEMINI_API_KEY` enables it, and `MENTOR_DAILY_LIMIT` (default 30) is one shared daily allowance for the mentor and the library; a failed model call is refunded. A per-user limit of 6 questions per minute and one request in flight per user apply. Answers are advisory and the cited notes are always shown so they can be checked.

## Interview quiz (spaced repetition)

`/library/quiz` turns the notes' "Interview Questions" sections into flashcards (about 1,400 questions from 215 notes in 7 subjects).

1. `node frontend/scripts/build-library-cards.mjs` (run after the sync script) extracts the Q&A pairs into `frontend/public/library-cards/<subject>.json`. A card id is a hash of the note address and the question, so a learner's schedule survives edits to an answer.
2. The browser loads the cards of the chosen subject; the server stores only each learner's schedule in `library_card_progress` (`GET /api/library/quiz`, `POST /api/library/quiz/review`, `DELETE /api/library/quiz`). Progress follows the account across devices.
3. A session is the due cards (most overdue first) plus up to 10 new ones, interleaved across notes. You read the question, reveal the answer and rate yourself Again / Hard / Good / Easy (keyboard: Space, 1-4). A missed card returns later in the same session and is scheduled for tomorrow.
4. Intervals reuse the problem-revision rules (`RevisionPolicy`): a new card is Again/Hard 1 day, Good 2, Easy 4; after that Hard x1.2, Good x2.2, Easy x3, capped at 180 days.

Reviews are self-assessed, like problem revision. No AI is involved, so the quiz works without `GEMINI_API_KEY`. Each note with questions has a "Quiz yourself" button.
