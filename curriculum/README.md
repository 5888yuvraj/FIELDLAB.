# FIELDLAB Curriculum Manifest

This directory contains the versioned, machine-readable curriculum baseline for **FIELDLAB**, generated from the authoritative syllabus reference (`public/assets/aistudio/FIELDLAB_Complete_Physics_Syllabus_Reference_ed89b63b.md`, edition `24 December 2026`, SHA-256 `ed89b63b707adc541c7436bd678778b81cfe5f6943eb201eea5f864f4842e694`).

> **Important disclaimer:** Inclusion, priority status, or listing in this manifest reflects **planned curriculum scope and selection decisions only**. It does **not** indicate that any branch, group, or concept has been implemented, tested, or verified in the Android application.

## Files

- `fieldlab-curriculum-v1.json` — Machine-readable syllabus manifest (`schemaVersion: "1.0.0"`, `curriculumVersion: "1.0.0"`).
- `README.md` — Schema documentation, source-integrity notes, and change-control rules.
- `FIELDLAB_Complete_Physics_Syllabus_Corrected_Reconstruction_2026-12-24.md` — Verbatim reference copy of the 24 December 2026 reconstructed syllabus and reconciliation register (preserves open `DQI-001` record).
- `../tools/test_curriculum_manifest.py` — Offline, standard-library-only validator and regression test suite.

## Organization & Summary Counts

| Metric | Value | Notes |
| --- | ---: | --- |
| Branches | 12 | `MF`, `M`, `G`, `F`, `W`, `E`, `C`, `EM`, `O`, `T`, `Q`, `A` |
| Groups | 70 | Across 6 branch-pair installments |
| Branch-declared concepts | 1,192 | Matches Section 1, Section 2, Section 3, and total listed ID positions |
| Individually enumerated concepts (Parts 1–5) | 892 | Exact IDs and verbatim names (`MF` through `T`) |
| Part 6 branch-declared concepts (`Q`, `A`) | 300 | Range-based grouped descriptions; individual enumeration incomplete |
| Part 6 listed ID positions (`Q1–Q150`, `A1–A150`) | 300 | Continuous 150 + 150 ID spans |
| Sum of all 70 group-header stated counts | 1,197 | +5 higher than 1,192 due to the documented `Q-A`/`Q-B`/`Q-D` source discrepancy |
| Priority groups | 63 | Intended for deeper math, simulations, experiments, and visualizations |
| Included, non-priority (non-postponed) groups | 6 | `MF-A`, `MF-B`, `G-A`, `F-A`, `C-A`, `EM-E` |
| Postponed groups | 1 | `F-D` (included & non-priority; scheduling deferral only) |
| Total included non-priority groups | 7 | 6 non-postponed + 1 postponed (`F-D`) |
| Excluded concepts | 0 | No concepts are excluded from the long-term syllabus |

### Branch-Pair Installments

| Installment | Branches | Declared Concepts | Priority / Total Groups |
| --- | --- | ---: | ---: |
| 1 | `MF + M` | 147 | 7 / 9 |
| 2 | `G + F` | 154 | 6 / 9 |
| 3 | `W + E` | 177 | 10 / 10 |
| 4 | `C + EM` | 223 | 11 / 13 |
| 5 | `O + T` | 191 | 9 / 9 |
| 6 | `Q + A` | 300 | 20 / 20 |
| **Total** | **12 branches** | **1,192** | **63 / 70** |

## Inclusion, Priority, and Postponement Semantics

- `inclusionStatus`: `"INCLUDED"` for all 70 groups (`0` excluded concepts).
- `isPriority` / `priorityStatus`: `true` / `"PRIORITY"` (63 groups) or `false` / `"NON_PRIORITY"` (7 groups). Priority defines intended depth of treatment, **not** implementation status.
- `postponementStatus`: `"POSTPONED"` only for `F-D` (*Surface tension and capillarity*, `F50–F59`, 10 concepts); `"NONE"` for the other 69 groups. Postponement records scheduling deferral—`F-D` remains included and non-priority.

## Schema Overview (`fieldlab-curriculum-v1.json`)

Top-level fields:
- `schemaVersion`, `curriculumVersion`, `referenceEdition`, `title`, `projectIntent`, `implementationStatusDisclaimer`
- `source` — Original filename, workspace path, byte size, line count, SHA-256 hash, and installment count.
- `summary` — Authoritative totals distinguishing branch-declared concepts (`1192`), individually enumerated concepts (`892`), Part 6 grouped-description totals (`300`), listed ID positions (`1192`), and the sum of group-header stated counts (`1197`).
- `branchPairs` — The 6 installment pairs with declared concept counts and `priorityGroups / totalGroups`.
- `branches[]` — Each branch has `code`, `name` (Section 2 directory label), optional `sectionHeadingName` (when the detailed syllabus heading differs, e.g., Branch `C`), `part`, `declaredConceptCount`, `enumeratedConceptCount`, `listedIdPositionCount`, `sumOfGroupHeaderDeclaredCounts`, `groupCount`, `priorityGroupCount`, and `groups[]`.
- `dataQualityIssues[]` — Structured register of all known source discrepancies and limitations (`DQI-001` through `DQI-004`).
- `sourceOverlapNotes[]` — Part 3 Stage 1 overlap note for `E1–E7`.
- `part6SourceIntegrityNotes[]` — Verbatim integrity notes from Part 6 of the reference markdown.
- `preservedEngineeringIntentions[]` — Global and domain-specific engineering intentions from Section 6 (intentions, not completion claims).
- `changeControlNotes[]` — Reference and governance rules from Section 7.

Per-group fields:
- `code`, `branchCode`, `title`, `idRange`
- `declaredConceptCount` — Exact count stated in the group's source header.
- `enumeratedConceptCount` — Number of entries in `concepts[]` (`0` for Part 6).
- `listedIdPositionCount` — Number of ID positions covered by individual concepts (Parts 1–5) or listed range spans (Part 6).
- `enumerationStatus` — `"COMPLETE"` (Parts 1–5) or `"INCOMPLETE_GROUPED_DESCRIPTIONS"` (Part 6).
- `inclusionStatus`, `isPriority`, `priorityStatus`, `postponementStatus`, `postponementNote`
- `concepts[]` — `{ "id", "name" }` entries for Parts 1–5; strictly `[]` for Part 6.
- `groupedDescriptions[]` — `[]` for Parts 1–5; verbatim `{ "idRange", "description" }` entries for Part 6.
- `sourceNotes[]`, `dataQualityIssues[]`

## Source Limitations & Known Discrepancies

1. **Branch `Q` header count vs. range inconsistency (`DQI-001`):**
   - Section 1, Section 2, Section 3, and the Part 6 branch header all declare `Q = 150` concepts (`Q1–Q150`), and the listed ranges across `Q-A` through `Q-J` cover exactly 150 continuous ID positions.
   - However, the individual `Q` group headers sum to **155** (`Q-A` states `15` but lists `Q1–Q12` [12 positions]; `Q-B` states `15` but lists `Q13–Q25` [13 positions]; `Q-D` states `20` matching `Q41–Q60` [20 positions]; the remaining 7 groups state `15` each matching their 15 ID positions).
   - This raises the sum of all 70 group-header counts to `1,197` (+5 vs `1,192`). All source values are preserved verbatim—no missing IDs or names are invented and no source counts are silently altered.
2. **Part 6 non-enumerated grouped descriptions (`DQI-002`):**
   - All 20 groups in `Q` and `A` are supplied as range-based grouped outlines. `concepts` is intentionally `[]` for every Part 6 group, and compound descriptions are stored verbatim in `groupedDescriptions`.
3. **Minor Branch `C` heading wording difference (`DQI-003`):**
   - Section 2 uses `"Current Electricity & Circuits"`, while the Part 4 heading uses `"Current Electricity & Electronic Circuits"`. Both are preserved (`name` and `sectionHeadingName`).
4. **Historical `F-D` postponement status (`DQI-004`):**
   - Earlier notes disagreed on whether `F-D` was postponed. The 24 December 2026 reference classifies `F-D` as postponed, included, and non-priority.

## Change-Control & Usage Guidelines

- **Validation:** Run `python3 tools/test_curriculum_manifest.py` (offline, Python standard library only) after any curriculum change.
- **No silent edits:** Never renumber existing concept IDs, fabricate individual Part 6 names, or silently alter `Q-A`/`Q-B`/`Q-D` header counts. Record future corrections explicitly in a new schema/curriculum version alongside a `dataQualityIssues` entry referencing the upstream source resolution.
- **Referencing in future stages:** Track implementation coverage separately (e.g., referencing branch/group codes and concept IDs from this manifest) rather than mutating this baseline syllabus file to store runtime status.
