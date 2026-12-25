#!/usr/bin/env python3
"""Offline, standard-library-only validator and regression tests for FIELDLAB curriculum manifest.

Validates curriculum/fieldlab-curriculum-v1.json for structural integrity, counts,
numbering continuity, priority/postponement semantics, Part 6 non-fabrication rules,
documented source discrepancies (including Q-A/Q-B/Q-D), and verbatim agreement with
the attached syllabus reference Markdown file.

Usage:
    python3 tools/test_curriculum_manifest.py
    python3 -m unittest tools/test_curriculum_manifest.py -v
"""

from __future__ import annotations

import copy
import hashlib
import json
import re
import sys
import unittest
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_MANIFEST_PATH = REPO_ROOT / "curriculum" / "fieldlab-curriculum-v1.json"
DEFAULT_SOURCE_PATH = (
    REPO_ROOT
    / "public"
    / "assets"
    / "aistudio"
    / "FIELDLAB_Complete_Physics_Syllabus_Reference_ed89b63b.md"
)

EXPECTED_BRANCH_ORDER = ["MF", "M", "G", "F", "W", "E", "C", "EM", "O", "T", "Q", "A"]
EXPECTED_BRANCH_DECLARED = {
    "MF": 55,
    "M": 92,
    "G": 75,
    "F": 79,
    "W": 100,
    "E": 77,
    "C": 118,
    "EM": 105,
    "O": 86,
    "T": 105,
    "Q": 150,
    "A": 150,
}
EXPECTED_BRANCH_PAIRS = [
    (["MF", "M"], 147, 7, 9),
    (["G", "F"], 154, 6, 9),
    (["W", "E"], 177, 10, 10),
    (["C", "EM"], 223, 11, 13),
    (["O", "T"], 191, 9, 9),
    (["Q", "A"], 300, 20, 20),
]
EXPECTED_NON_PRIORITY_NON_POSTPONED = {"MF-A", "MF-B", "G-A", "F-A", "C-A", "EM-E"}
EXPECTED_POSTPONED = {"F-D"}
REQUIRED_TOP_LEVEL_KEYS = {
    "schemaVersion",
    "curriculumVersion",
    "referenceEdition",
    "title",
    "projectIntent",
    "implementationStatusDisclaimer",
    "source",
    "summary",
    "branchPairs",
    "branches",
    "dataQualityIssues",
    "sourceOverlapNotes",
    "part6SourceIntegrityNotes",
    "preservedEngineeringIntentions",
    "changeControlNotes",
}
REQUIRED_GROUP_KEYS = {
    "code",
    "branchCode",
    "title",
    "idRange",
    "declaredConceptCount",
    "enumeratedConceptCount",
    "listedIdPositionCount",
    "enumerationStatus",
    "inclusionStatus",
    "isPriority",
    "priorityStatus",
    "postponementStatus",
    "postponementNote",
    "concepts",
    "groupedDescriptions",
    "sourceNotes",
    "dataQualityIssues",
}

_ID_RE = re.compile(r"^([A-Z]+)(\d+)$")
_RANGE_RE = re.compile(r"^([A-Z]+)(\d+)–([A-Z]+)(\d+)$")


def _parse_id(cid: str) -> tuple[str, int] | None:
    m = _ID_RE.match(cid)
    if not m:
        return None
    return m.group(1), int(m.group(2))


def _parse_range(id_range: str) -> tuple[str, int, str, int] | None:
    m = _RANGE_RE.match(id_range)
    if not m:
        return None
    return m.group(1), int(m.group(2)), m.group(3), int(m.group(4))


def validate_manifest(
    manifest: dict[str, Any],
    source_path: Path | None = None,
) -> list[str]:
    """Return a list of validation error strings (empty list means valid)."""
    errors: list[str] = []

    if not isinstance(manifest, dict):
        return ["Manifest root must be a JSON object."]

    missing_top = sorted(REQUIRED_TOP_LEVEL_KEYS - set(manifest.keys()))
    if missing_top:
        errors.append(f"Missing top-level keys: {missing_top}")

    if not isinstance(manifest.get("schemaVersion"), str) or not manifest["schemaVersion"]:
        errors.append("schemaVersion must be a non-empty string.")
    if not isinstance(manifest.get("curriculumVersion"), str) or not manifest["curriculumVersion"]:
        errors.append("curriculumVersion must be a non-empty string.")

    branches = manifest.get("branches")
    if not isinstance(branches, list):
        errors.append("branches must be a list.")
        return errors

    if len(branches) != 12:
        errors.append(f"Expected 12 branches, found {len(branches)}.")

    branch_codes: list[str] = []
    seen_branch_codes: set[str] = set()
    seen_group_codes: set[str] = set()
    seen_concept_ids: set[str] = set()
    branch_map: dict[str, dict[str, Any]] = {}
    all_groups: list[dict[str, Any]] = []

    total_branch_declared = 0
    total_group_header_declared = 0
    total_enumerated = 0
    total_listed_id_positions = 0
    part6_declared = 0
    part6_listed_positions = 0
    part6_group_header_sum = 0
    part6_group_count = 0

    priority_groups: list[str] = []
    non_priority_non_postponed: list[str] = []
    postponed_groups: list[str] = []
    excluded_groups: list[str] = []

    for br in branches:
        b_code = br.get("code")
        if not isinstance(b_code, str) or not b_code:
            errors.append("Branch entry missing valid code.")
            continue
        if b_code in seen_branch_codes:
            errors.append(f"Duplicate branch code: {b_code}")
        seen_branch_codes.add(b_code)
        branch_codes.append(b_code)
        branch_map[b_code] = br

        b_declared = br.get("declaredConceptCount")
        if b_declared != EXPECTED_BRANCH_DECLARED.get(b_code):
            errors.append(
                f"Branch {b_code} declaredConceptCount={b_declared}, "
                f"expected {EXPECTED_BRANCH_DECLARED.get(b_code)}."
            )
        if isinstance(b_declared, int):
            total_branch_declared += b_declared

        groups = br.get("groups")
        if not isinstance(groups, list) or not groups:
            errors.append(f"Branch {b_code} must contain a non-empty groups list.")
            continue

        if br.get("groupCount") != len(groups):
            errors.append(
                f"Branch {b_code} groupCount={br.get('groupCount')} != actual groups={len(groups)}."
            )

        is_part6 = br.get("part") == 6
        if is_part6:
            part6_declared += b_declared if isinstance(b_declared, int) else 0

        br_enum_count = 0
        br_listed_count = 0
        br_header_sum = 0
        br_prio_count = 0
        br_id_numbers: list[int] = []

        for grp in groups:
            all_groups.append(grp)
            missing_g = sorted(REQUIRED_GROUP_KEYS - set(grp.keys()))
            g_code = grp.get("code", "<unknown>")
            if missing_g:
                errors.append(f"Group {g_code} missing keys: {missing_g}")

            if not isinstance(g_code, str) or not g_code.startswith(f"{b_code}-"):
                errors.append(f"Group {g_code} does not match parent branch {b_code}.")
            if g_code in seen_group_codes:
                errors.append(f"Duplicate group code: {g_code}")
            seen_group_codes.add(g_code)

            if grp.get("branchCode") != b_code:
                errors.append(f"Group {g_code} branchCode={grp.get('branchCode')} != {b_code}.")

            title = grp.get("title")
            if not isinstance(title, str) or not title.strip():
                errors.append(f"Group {g_code} has empty title.")

            if grp.get("inclusionStatus") != "INCLUDED":
                excluded_groups.append(g_code)
                errors.append(
                    f"Group {g_code} inclusionStatus={grp.get('inclusionStatus')} (expected INCLUDED)."
                )

            is_prio = grp.get("isPriority")
            prio_status = grp.get("priorityStatus")
            post_status = grp.get("postponementStatus")
            if is_prio is True and prio_status == "PRIORITY":
                priority_groups.append(g_code)
                br_prio_count += 1
            elif is_prio is False and prio_status == "NON_PRIORITY":
                if post_status == "POSTPONED":
                    postponed_groups.append(g_code)
                elif post_status == "NONE":
                    non_priority_non_postponed.append(g_code)
                else:
                    errors.append(f"Group {g_code} invalid postponementStatus={post_status}.")
            else:
                errors.append(
                    f"Group {g_code} inconsistent priority fields: isPriority={is_prio}, priorityStatus={prio_status}."
                )

            if post_status == "POSTPONED" and not grp.get("postponementNote"):
                errors.append(f"Postponed group {g_code} must include postponementNote.")

            decl_cnt = grp.get("declaredConceptCount")
            if not isinstance(decl_cnt, int) or decl_cnt <= 0:
                errors.append(f"Group {g_code} declaredConceptCount must be a positive int.")
                decl_cnt = 0
            br_header_sum += decl_cnt
            total_group_header_declared += decl_cnt

            concepts = grp.get("concepts")
            grouped_desc = grp.get("groupedDescriptions")
            if not isinstance(concepts, list) or not isinstance(grouped_desc, list):
                errors.append(f"Group {g_code} concepts and groupedDescriptions must be lists.")
                continue

            if is_part6:
                part6_group_count += 1
                part6_group_header_sum += decl_cnt
                if grp.get("enumerationStatus") != "INCOMPLETE_GROUPED_DESCRIPTIONS":
                    errors.append(
                        f"Part 6 group {g_code} enumerationStatus={grp.get('enumerationStatus')} "
                        "(expected INCOMPLETE_GROUPED_DESCRIPTIONS)."
                    )
                if len(concepts) != 0:
                    errors.append(
                        f"Part 6 group {g_code} must not fabricate individual concepts (found {len(concepts)})."
                    )
                if grp.get("enumeratedConceptCount") != 0:
                    errors.append(f"Part 6 group {g_code} enumeratedConceptCount must be 0.")
                if not grouped_desc:
                    errors.append(f"Part 6 group {g_code} must preserve groupedDescriptions.")

                grp_range_nums: list[int] = []
                for gd in grouped_desc:
                    rng = gd.get("idRange", "")
                    desc = gd.get("description", "")
                    parsed = _parse_range(rng)
                    if not parsed or parsed[0] != b_code or parsed[2] != b_code or parsed[3] < parsed[1]:
                        errors.append(f"Part 6 group {g_code} invalid groupedDescriptions idRange '{rng}'.")
                        continue
                    if not isinstance(desc, str) or not desc.strip():
                        errors.append(f"Part 6 group {g_code} range '{rng}' has empty description.")
                    grp_range_nums.extend(range(parsed[1], parsed[3] + 1))

                if grp_range_nums:
                    expected_grp_seq = list(range(grp_range_nums[0], grp_range_nums[-1] + 1))
                    if grp_range_nums != expected_grp_seq:
                        errors.append(f"Part 6 group {g_code} grouped range IDs are not contiguous: {grp_range_nums}.")
                    expected_id_range = f"{b_code}{grp_range_nums[0]}–{b_code}{grp_range_nums[-1]}"
                    if grp.get("idRange") != expected_id_range:
                        errors.append(
                            f"Part 6 group {g_code} idRange='{grp.get('idRange')}' != '{expected_id_range}'."
                        )
                    br_id_numbers.extend(grp_range_nums)

                listed_pos = len(grp_range_nums)
                if grp.get("listedIdPositionCount") != listed_pos:
                    errors.append(
                        f"Part 6 group {g_code} listedIdPositionCount={grp.get('listedIdPositionCount')} != {listed_pos}."
                    )
                br_listed_count += listed_pos
                part6_listed_positions += listed_pos
                total_listed_id_positions += listed_pos

                if listed_pos != decl_cnt and not grp.get("dataQualityIssues"):
                    errors.append(
                        f"Part 6 group {g_code} has count mismatch ({decl_cnt} vs {listed_pos}) "
                        "without a recorded dataQualityIssues entry."
                    )
            else:
                if grp.get("enumerationStatus") != "COMPLETE":
                    errors.append(
                        f"Part 1–5 group {g_code} enumerationStatus={grp.get('enumerationStatus')} (expected COMPLETE)."
                    )
                if grouped_desc:
                    errors.append(f"Part 1–5 group {g_code} should have empty groupedDescriptions.")
                if len(concepts) != decl_cnt:
                    errors.append(
                        f"Group {g_code} enumerated concept count ({len(concepts)}) != declared ({decl_cnt})."
                    )
                if grp.get("enumeratedConceptCount") != len(concepts):
                    errors.append(
                        f"Group {g_code} enumeratedConceptCount={grp.get('enumeratedConceptCount')} != {len(concepts)}."
                    )
                if grp.get("listedIdPositionCount") != len(concepts):
                    errors.append(
                        f"Group {g_code} listedIdPositionCount={grp.get('listedIdPositionCount')} != {len(concepts)}."
                    )

                grp_nums: list[int] = []
                for c in concepts:
                    cid = c.get("id", "")
                    cname = c.get("name", "")
                    if not isinstance(cname, str) or not cname.strip():
                        errors.append(f"Group {g_code} concept {cid} has empty name.")
                    parsed = _parse_id(cid)
                    if not parsed or parsed[0] != b_code:
                        errors.append(f"Group {g_code} invalid concept ID '{cid}' for branch {b_code}.")
                        continue
                    if cid in seen_concept_ids:
                        errors.append(f"Duplicate concept ID: {cid}")
                    seen_concept_ids.add(cid)
                    grp_nums.append(parsed[1])
                    br_id_numbers.append(parsed[1])

                if grp_nums:
                    expected_grp_seq = list(range(grp_nums[0], grp_nums[-1] + 1))
                    if grp_nums != expected_grp_seq:
                        errors.append(f"Group {g_code} concept IDs are not contiguous.")
                    expected_rng = f"{b_code}{grp_nums[0]}–{b_code}{grp_nums[-1]}"
                    if grp.get("idRange") != expected_rng:
                        errors.append(f"Group {g_code} idRange='{grp.get('idRange')}' != '{expected_rng}'.")

                br_enum_count += len(concepts)
                br_listed_count += len(concepts)
                total_enumerated += len(concepts)
                total_listed_id_positions += len(concepts)

        if br.get("priorityGroupCount") != br_prio_count:
            errors.append(
                f"Branch {b_code} priorityGroupCount={br.get('priorityGroupCount')} != {br_prio_count}."
            )
        if br.get("enumeratedConceptCount") != br_enum_count:
            errors.append(
                f"Branch {b_code} enumeratedConceptCount={br.get('enumeratedConceptCount')} != {br_enum_count}."
            )
        if br.get("listedIdPositionCount") != br_listed_count:
            errors.append(
                f"Branch {b_code} listedIdPositionCount={br.get('listedIdPositionCount')} != {br_listed_count}."
            )
        if br.get("sumOfGroupHeaderDeclaredCounts") != br_header_sum:
            errors.append(
                f"Branch {b_code} sumOfGroupHeaderDeclaredCounts="
                f"{br.get('sumOfGroupHeaderDeclaredCounts')} != {br_header_sum}."
            )

        if isinstance(b_declared, int):
            expected_branch_seq = list(range(1, b_declared + 1))
            if br_id_numbers != expected_branch_seq:
                errors.append(
                    f"Branch {b_code} ID sequence is not continuous 1..{b_declared} "
                    f"(got {len(br_id_numbers)} entries)."
                )

    if branch_codes != EXPECTED_BRANCH_ORDER:
        errors.append(f"Branch order {branch_codes} != expected {EXPECTED_BRANCH_ORDER}.")

    if len(all_groups) != 70:
        errors.append(f"Expected 70 groups, found {len(all_groups)}.")
    if total_branch_declared != 1192:
        errors.append(f"Branch-declared total={total_branch_declared}, expected 1192.")
    if total_listed_id_positions != 1192:
        errors.append(f"Listed ID positions total={total_listed_id_positions}, expected 1192.")
    if total_group_header_declared != 1197:
        errors.append(f"Group-header stated sum={total_group_header_declared}, expected 1197.")
    if total_enumerated != 892:
        errors.append(f"Enumerated Parts 1–5 concepts={total_enumerated}, expected 892.")
    if len(seen_concept_ids) != 892:
        errors.append(f"Unique enumerated concept IDs={len(seen_concept_ids)}, expected 892.")
    if part6_group_count != 20:
        errors.append(f"Part 6 group count={part6_group_count}, expected 20.")
    if part6_declared != 300:
        errors.append(f"Part 6 branch-declared concepts={part6_declared}, expected 300.")
    if part6_listed_positions != 300:
        errors.append(f"Part 6 listed ID positions={part6_listed_positions}, expected 300.")
    if part6_group_header_sum != 305:
        errors.append(f"Part 6 group-header sum={part6_group_header_sum}, expected 305.")

    if len(priority_groups) != 63:
        errors.append(f"Expected 63 priority groups, found {len(priority_groups)}.")
    if set(non_priority_non_postponed) != EXPECTED_NON_PRIORITY_NON_POSTPONED:
        errors.append(
            f"Non-priority (non-postponed) groups={sorted(non_priority_non_postponed)} "
            f"!= expected {sorted(EXPECTED_NON_PRIORITY_NON_POSTPONED)}."
        )
    if set(postponed_groups) != EXPECTED_POSTPONED:
        errors.append(
            f"Postponed groups={sorted(postponed_groups)} != expected {sorted(EXPECTED_POSTPONED)}."
        )
    if excluded_groups:
        errors.append(f"Unexpected excluded groups: {excluded_groups}")

    # Verify summary block matches computed totals
    summary = manifest.get("summary", {})
    expected_summary_fields = {
        "branches": 12,
        "groups": 70,
        "declaredConcepts": 1192,
        "enumeratedConcepts": 892,
        "groupedDescriptionDeclaredConcepts": 300,
        "part6ListedIdPositions": 300,
        "listedIdPositionsTotal": 1192,
        "sumOfGroupHeaderDeclaredCounts": 1197,
        "part6SumOfGroupHeaderDeclaredCounts": 305,
        "priorityGroups": 63,
        "includedNonPriorityGroups": 6,
        "postponedGroups": 1,
        "totalIncludedNonPriorityGroups": 7,
        "excludedConcepts": 0,
    }
    for k, exp_v in expected_summary_fields.items():
        if summary.get(k) != exp_v:
            errors.append(f"summary.{k}={summary.get(k)}, expected {exp_v}.")

    # Verify branch-pair reconciliation
    pairs = manifest.get("branchPairs")
    if not isinstance(pairs, list) or len(pairs) != 6:
        errors.append("branchPairs must contain exactly 6 installment entries.")
    else:
        for idx, (exp_codes, exp_concepts, exp_prio, exp_total_grp) in enumerate(EXPECTED_BRANCH_PAIRS):
            pair = pairs[idx]
            if pair.get("branchCodes") != exp_codes:
                errors.append(f"branchPairs[{idx}] branchCodes={pair.get('branchCodes')} != {exp_codes}.")
            if pair.get("declaredConcepts") != exp_concepts:
                errors.append(f"branchPairs[{idx}] declaredConcepts={pair.get('declaredConcepts')} != {exp_concepts}.")
            if pair.get("priorityGroups") != exp_prio or pair.get("totalGroups") != exp_total_grp:
                errors.append(
                    f"branchPairs[{idx}] priority/total={pair.get('priorityGroups')}/{pair.get('totalGroups')} "
                    f"!= {exp_prio}/{exp_total_grp}."
                )
            calc_concepts = sum(branch_map[c]["declaredConceptCount"] for c in exp_codes if c in branch_map)
            calc_prio = sum(branch_map[c]["priorityGroupCount"] for c in exp_codes if c in branch_map)
            calc_grp = sum(branch_map[c]["groupCount"] for c in exp_codes if c in branch_map)
            if (calc_concepts, calc_prio, calc_grp) != (exp_concepts, exp_prio, exp_total_grp):
                errors.append(
                    f"branchPairs[{idx}] does not reconcile with branches: "
                    f"computed {calc_concepts}, {calc_prio}/{calc_grp}."
                )

    # Verify Q-A/Q-B/Q-D, Part 6, C heading variance, and F-D data quality issues are recorded
    dqi_list = manifest.get("dataQualityIssues")
    if not isinstance(dqi_list, list):
        errors.append("dataQualityIssues must be a list.")
    else:
        dqi_by_id = {d.get("id"): d for d in dqi_list if isinstance(d, dict)}
        for req_id in ("DQI-001", "DQI-002", "DQI-003", "DQI-004"):
            if req_id not in dqi_by_id:
                errors.append(f"Missing required dataQualityIssues entry: {req_id}")
        if "DQI-001" in dqi_by_id:
            affected = set(dqi_by_id["DQI-001"].get("affectedGroups", []))
            if not {"Q-A", "Q-B"}.issubset(affected):
                errors.append("DQI-001 must flag Q-A and Q-B inconsistency.")

    # Verify specific known Q-A / Q-B / Q-D source facts
    q_groups = {g["code"]: g for g in branch_map.get("Q", {}).get("groups", [])}
    if q_groups:
        if (q_groups["Q-A"]["declaredConceptCount"], q_groups["Q-A"]["listedIdPositionCount"], q_groups["Q-A"]["idRange"]) != (15, 12, "Q1–Q12"):
            errors.append(f"Q-A mismatch: {q_groups['Q-A']}")
        if (q_groups["Q-B"]["declaredConceptCount"], q_groups["Q-B"]["listedIdPositionCount"], q_groups["Q-B"]["idRange"]) != (15, 13, "Q13–Q25"):
            errors.append(f"Q-B mismatch: {q_groups['Q-B']}")
        if (q_groups["Q-D"]["declaredConceptCount"], q_groups["Q-D"]["listedIdPositionCount"], q_groups["Q-D"]["idRange"]) != (20, 20, "Q41–Q60"):
            errors.append(f"Q-D mismatch: {q_groups['Q-D']}")

    # Cross-check verbatim against the reference syllabus markdown if provided
    if source_path is not None and source_path.is_file():
        errors.extend(_cross_check_against_source(manifest, source_path))

    return errors


def _cross_check_against_source(manifest: dict[str, Any], source_path: Path) -> list[str]:
    errors: list[str] = []
    raw_bytes = source_path.read_bytes()
    actual_sha = hashlib.sha256(raw_bytes).hexdigest()
    recorded_sha = manifest.get("source", {}).get("sha256")
    if recorded_sha != actual_sha:
        errors.append(f"Source SHA-256 mismatch: manifest={recorded_sha} != disk={actual_sha}.")

    lines = raw_bytes.decode("utf-8").splitlines()
    re_group_p15 = re.compile(
        r"^\*\*([A-Z]{1,2}-[A-J])\.\s+(.+?)\*\*\s+\(([A-Z]+\d+–[A-Z]+\d+);\s+(\d+)\s+listed entries;\s+(priority|non-priority|postponed)\)$"
    )
    re_concept_p15 = re.compile(r"^- \*\*([A-Z]+\d+)\*\* — (.+)$")
    re_group_p6 = re.compile(
        r"^\*\*([A-Z]{1,2}-[A-J])\.\s+(.+?)\*\*\s+—\s+(\d+)\s+concepts stated$"
    )
    re_range_p6 = re.compile(r"^- ([A-Z]+\d+–[A-Z]+\d+):\s+(.+)$")

    src_group_titles: dict[str, str] = {}
    src_concepts: dict[str, str] = {}
    src_grouped: dict[str, list[tuple[str, str]]] = {}
    cur_g: str | None = None
    in_p6 = False

    for line in lines:
        if line.startswith("### Part 6"):
            in_p6 = True
            cur_g = None
            continue
        if line.startswith("#### Part 6 numbering"):
            break
        m = re_group_p15.match(line)
        if m:
            cur_g = m.group(1)
            src_group_titles[cur_g] = m.group(2)
            continue
        m = re_concept_p15.match(line)
        if m:
            src_concepts[m.group(1)] = m.group(2)
            continue
        m = re_group_p6.match(line)
        if m and in_p6:
            cur_g = m.group(1)
            src_group_titles[cur_g] = m.group(2)
            src_grouped[cur_g] = []
            continue
        m = re_range_p6.match(line)
        if m and in_p6 and cur_g is not None:
            src_grouped[cur_g].append((m.group(1), m.group(2)))

    manifest_groups = {
        g["code"]: g for b in manifest.get("branches", []) for g in b.get("groups", [])
    }
    manifest_concepts = {
        c["id"]: c["name"]
        for g in manifest_groups.values()
        for c in g.get("concepts", [])
    }

    if set(manifest_groups.keys()) != set(src_group_titles.keys()):
        errors.append("Manifest group codes differ from source Markdown group codes.")
    for g_code, exp_title in src_group_titles.items():
        act_title = manifest_groups.get(g_code, {}).get("title")
        if act_title != exp_title:
            errors.append(f"Group {g_code} title mismatch: manifest='{act_title}' != source='{exp_title}'.")

    if manifest_concepts != src_concepts:
        missing = sorted(set(src_concepts) - set(manifest_concepts))
        extra = sorted(set(manifest_concepts) - set(src_concepts))
        changed = sorted(
            cid for cid in set(src_concepts) & set(manifest_concepts)
            if src_concepts[cid] != manifest_concepts[cid]
        )
        errors.append(
            f"Parts 1–5 concepts mismatch vs source (missing={len(missing)}, extra={len(extra)}, changed={len(changed)})."
        )

    for g_code, exp_items in src_grouped.items():
        act_items = [
            (gd.get("idRange"), gd.get("description"))
            for gd in manifest_groups.get(g_code, {}).get("groupedDescriptions", [])
        ]
        if act_items != exp_items:
            errors.append(f"Part 6 group {g_code} groupedDescriptions differ from source Markdown.")

    return errors


class CurriculumManifestTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.manifest = json.loads(DEFAULT_MANIFEST_PATH.read_text(encoding="utf-8"))

    def test_manifest_passes_all_checks_and_source_cross_check(self) -> None:
        self.assertTrue(DEFAULT_SOURCE_PATH.is_file(), f"Missing source file: {DEFAULT_SOURCE_PATH}")
        errors = validate_manifest(self.manifest, DEFAULT_SOURCE_PATH)
        self.assertEqual(errors, [], "\n".join(errors))

    def test_rejects_fabricated_part6_concept(self) -> None:
        bad = copy.deepcopy(self.manifest)
        q_branch = next(b for b in bad["branches"] if b["code"] == "Q")
        q_branch["groups"][0]["concepts"].append({"id": "Q13", "name": "Invented concept"})
        errors = validate_manifest(bad)
        self.assertTrue(any("must not fabricate individual concepts" in e for e in errors), errors)

    def test_rejects_duplicate_concept_id(self) -> None:
        bad = copy.deepcopy(self.manifest)
        mf_branch = next(b for b in bad["branches"] if b["code"] == "MF")
        mf_branch["groups"][0]["concepts"][1]["id"] = "MF1"
        errors = validate_manifest(bad)
        self.assertTrue(any("Duplicate concept ID: MF1" in e for e in errors), errors)

    def test_rejects_wrong_declared_total(self) -> None:
        bad = copy.deepcopy(self.manifest)
        bad["summary"]["declaredConcepts"] = 1190
        errors = validate_manifest(bad)
        self.assertTrue(any("summary.declaredConcepts=1190" in e for e in errors), errors)

    def test_rejects_unexpected_postponed_group(self) -> None:
        bad = copy.deepcopy(self.manifest)
        m_branch = next(b for b in bad["branches"] if b["code"] == "M")
        m_branch["groups"][0]["isPriority"] = False
        m_branch["groups"][0]["priorityStatus"] = "NON_PRIORITY"
        m_branch["groups"][0]["postponementStatus"] = "POSTPONED"
        m_branch["groups"][0]["postponementNote"] = "Invalid postponement"
        errors = validate_manifest(bad)
        self.assertTrue(any("Postponed groups=" in e for e in errors), errors)

    def test_rejects_missing_qa_qb_data_quality_issue(self) -> None:
        bad = copy.deepcopy(self.manifest)
        bad["dataQualityIssues"] = [d for d in bad["dataQualityIssues"] if d["id"] != "DQI-001"]
        errors = validate_manifest(bad)
        self.assertTrue(any("DQI-001" in e for e in errors), errors)

    def test_rejects_tampered_concept_name_against_source(self) -> None:
        bad = copy.deepcopy(self.manifest)
        mf_branch = next(b for b in bad["branches"] if b["code"] == "MF")
        mf_branch["groups"][0]["concepts"][0]["name"] = "Modified name"
        errors = validate_manifest(bad, DEFAULT_SOURCE_PATH)
        self.assertTrue(any("changed=1" in e for e in errors), errors)

    def test_rejects_excluded_group(self) -> None:
        bad = copy.deepcopy(self.manifest)
        f_branch = next(b for b in bad["branches"] if b["code"] == "F")
        fd = next(g for g in f_branch["groups"] if g["code"] == "F-D")
        fd["inclusionStatus"] = "EXCLUDED"
        errors = validate_manifest(bad)
        self.assertTrue(any("Unexpected excluded groups" in e for e in errors), errors)


def main() -> int:
    manifest = json.loads(DEFAULT_MANIFEST_PATH.read_text(encoding="utf-8"))
    errors = validate_manifest(manifest, DEFAULT_SOURCE_PATH)
    if errors:
        print(f"FAIL — {len(errors)} curriculum manifest error(s):")
        for err in errors:
            print(f"  - {err}")
        return 1

    s = manifest["summary"]
    print("PASS — FIELDLAB curriculum manifest validated successfully.")
    print(f"  Manifest:  {DEFAULT_MANIFEST_PATH.relative_to(REPO_ROOT)}")
    print(f"  Source:    {DEFAULT_SOURCE_PATH.relative_to(REPO_ROOT)}")
    print(f"  Schema:    v{manifest['schemaVersion']} / Curriculum v{manifest['curriculumVersion']}")
    print(
        f"  Totals:    {s['branches']} branches, {s['groups']} groups, "
        f"{s['declaredConcepts']} branch-declared concepts, {s['listedIdPositionsTotal']} listed ID positions, "
        f"{s['sumOfGroupHeaderDeclaredCounts']} sum of group headers (+5 Q-branch source discrepancy)"
    )
    print(
        f"  Coverage:  {s['enumeratedConcepts']} individually enumerated (Parts 1–5), "
        f"{s['groupedDescriptionDeclaredConcepts']} Part 6 branch-declared (0 fabricated individual entries)"
    )
    print(
        f"  Selection: {s['priorityGroups']} priority, "
        f"{s['includedNonPriorityGroups']} included non-priority (non-postponed), "
        f"{s['postponedGroups']} postponed ({', '.join(s['postponedGroupCodes'])}), "
        f"{s['excludedConcepts']} excluded"
    )
    return 0


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "--unittest":
        sys.argv.pop(1)
        unittest.main()
    else:
        raise SystemExit(main())
