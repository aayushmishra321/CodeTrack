# Dataset analysis

Source: `https://github.com/aayushmishra321/leetcode-company-wise-problems` (HEAD analysed: `fd80a9a`, committed 2026-12-20).
The repo's README says the lists are "updated as of 1 June 2025". Both dates are stored and shown (`source_commit_date`, `source_stated_as_of`).

## Measured facts (full scan, not sampled)

| Fact | Value |
|---|---|
| Company folders | **470** |
| CSV files | **2,350** (470 x 5) |
| Data rows | **34,192** |
| Malformed rows (column-count mismatch) | 0 |
| Unique problems (normalised URL) | **3,393** |
| Distinct topics | **174** |
| Rows with empty Topics | 256 |
| Difficulty values | EASY 8,667 / MEDIUM 19,311 / HARD 6,214 |
| Links not matching `https://leetcode.com/problems/<slug>` | 0 |
| Title conflicts for one URL | 0 |
| Duplicate URLs inside one file | 0 |
| Folder names with special characters | `Larsen & Toubro`, `Lowe's` |
| Company slug collisions | 0 |

### Schema drift: the `Topics` column is optional
Files with the 5-column header (no `Topics`): 1 Thirty Days 412/470, 2 Three Months 340/470, 3 Six Months 280/470,
4 More Than Six Months 99/470, 5 All 47/470. The importer reads columns by header name and treats a missing column as "no topics from this file".
Topics for a problem are the **union** across every file that carries them.

### Acceptance Rate is NOT a usable percentage
Values range 0.0014 to 0.0095 (median 0.0059). Two Sum is 0.0058, but its real acceptance is roughly 55%.
The same problem has different values in different files (1,306 of 3,393 URLs have more than one value, differing only at float-noise precision).
The values look like a normalised score, not a fraction. Decision: store the raw value per (company, period), never render it as a percent,
and keep the "Acceptance sort/filter" disabled until a validated source exists (see `docs/04-roadmap.md`).

### Frequency
Range 5.0-100.0, with 4,490 rows at exactly 5.0 and 1,397 at exactly 100.0 (clamped/normalised). It is a relative per-file score, not an occurrence count.
The UI labels it "Frequency score" and the API field is `frequencyScore`.

### Licensing
The repo ships **no LICENSE file**; by default that means all rights reserved. Content is also derived from LeetCode titles/links/topics.
Consequences: (1) this project never commits or redistributes the CSVs, the importer reads them at runtime from a separate clone;
(2) we store only metadata + the original link, never problem statements; (3) a public deployment should obtain the dataset owner's permission
(the owner appears to be the same person as the requester, so a LICENSE could simply be added upstream).

### Companies with no questions
**47 of the 470 companies** (e.g. Notion, Zillow, Palantir Technologies, Electronic Arts) have all five CSVs present but header-only.
They are imported (the brief says every company) and shown with 0 problems and an honest empty state, never hidden or padded.
