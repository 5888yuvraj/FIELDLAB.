#!/usr/bin/env python3
"""Offline, standard-library-only Kotlin/JUnit test-inventory audit tool for FIELDLAB.

Inspects Kotlin unit-test source files and JUnit XML reports directly from disk,
compares source and XML inventories (including suite/method identities and
duplicate checks), records SHA-256 input hashes and counting methodology, and
outputs a concise human-readable summary plus an optional machine-readable JSON
report.

Never hardcodes expected counts as discovered values. Any expected baseline
must be supplied explicitly via --expect-* flags and is reported separately.
"""

from __future__ import annotations

import argparse
import dataclasses
import datetime as dt
import hashlib
import json
import pathlib
import re
import sys
import xml.etree.ElementTree as ET
from typing import Any

TOOL_VERSION = "1.0.0"

METHODOLOGY_NOTES = [
    "Source discovery scans sorted **/*.kt files under --source-dir.",
    (
        "Kotlin lexer strips // line comments, nested /* */ block comments, "
        "raw triple-quoted strings (\"\"\"...\"\"\"), double-quoted strings "
        "(tracking ${...} template braces), and char literals before matching "
        "@Test / @Ignore annotations and declarations."
    ),
    (
        "Active @Test count equals @Test methods that are not annotated with "
        "@Ignore and are not enclosed in an @Ignore class. Unattached @Test, "
        "import/type aliases of Test/Ignore, class-level @Ignore, "
        "@ParameterizedTest/@TestFactory, nested test classes, multiple test "
        "classes per file, or unterminated comments/literals are flagged as "
        "ambiguities and fail closed."
    ),
    (
        "XML discovery scans sorted TEST-*.xml files under --xml-dir, parses "
        "each file with xml.etree.ElementTree, and cross-checks root/testsuite "
        "count attributes against actual child <testcase>, <failure>, <error>, "
        "and <skipped> elements."
    ),
    (
        "Input SHA-256 hashes are computed over exact raw file bytes. Aggregate "
        "digests hash the UTF-8 JSON array of sorted [relative_path, sha256] pairs."
    ),
]

TEST_ANNOTATION_NAMES = {"Test", "org.junit.Test"}
IGNORE_ANNOTATION_NAMES = {"Ignore", "org.junit.Ignore"}
UNSUPPORTED_ANNOTATION_NAMES = {
    "ParameterizedTest",
    "TestFactory",
    "RepeatedTest",
    "org.junit.jupiter.params.ParameterizedTest",
    "org.junit.jupiter.api.TestFactory",
    "org.junit.jupiter.api.RepeatedTest",
}
MODIFIER_KEYWORDS = {
    "public",
    "private",
    "protected",
    "internal",
    "open",
    "final",
    "abstract",
    "override",
    "inline",
    "infix",
    "operator",
    "suspend",
    "tailrec",
    "external",
    "actual",
    "expect",
    "data",
    "sealed",
    "inner",
    "enum",
    "annotation",
    "value",
}


@dataclasses.dataclass(frozen=True)
class SourceTestMethod:
    suite_name: str
    method_name: str
    file_path: str
    line: int
    ignored: bool


@dataclasses.dataclass(frozen=True)
class FileHashRecord:
    path: str
    sha256: str
    size_bytes: int


@dataclasses.dataclass
class LexResult:
    masked_code: str
    issues: list[str]


def sha256_file(path: pathlib.Path) -> tuple[str, int]:
    digest = hashlib.sha256()
    total = 0
    with path.open("rb") as fh:
        while True:
            chunk = fh.read(65536)
            if not chunk:
                break
            digest.update(chunk)
            total += len(chunk)
    return digest.hexdigest(), total


def aggregate_sha256(records: list[FileHashRecord]) -> str:
    payload = [[r.path, r.sha256] for r in sorted(records, key=lambda r: r.path)]
    encoded = json.dumps(payload, separators=(",", ":"), ensure_ascii=True).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()


def relative_posix(path: pathlib.Path, root: pathlib.Path) -> str:
    try:
        return path.resolve().relative_to(root.resolve()).as_posix()
    except ValueError:
        return path.as_posix()


def mask_kotlin_comments_and_literals(source: str, rel_path: str) -> LexResult:
    """Replace comments, string literals, and char literals with spaces while preserving newlines."""
    n = len(source)
    out = [" "] * n
    issues: list[str] = []
    # State stack entries:
    # ("code",)
    # ("string", brace_depth_on_entry) — inside "..." string, tracking ${...}
    # ("raw_string", brace_depth_on_entry) — inside """...""" string
    # ("template_expr", return_mode, brace_depth_delta)
    state: str = "code"
    block_comment_depth = 0
    line_num = 1
    template_stack: list[tuple[str, int]] = []  # (enclosing_string_mode, open_brace_count)
    i = 0

    def keep_char(idx: int) -> None:
        out[idx] = source[idx]

    def keep_newline(idx: int) -> None:
        nonlocal line_num
        if source[idx] == "\n":
            out[idx] = "\n"
            line_num += 1

    def scan_template_expr_start(idx: int, enclosing_mode: str) -> int:
        # source[idx:idx+2] == "${"
        keep_newline(idx)
        template_stack.append((enclosing_mode, 1))
        return idx + 2

    while i < n:
        ch = source[i]
        nxt = source[i + 1] if i + 1 < n else ""

        if state == "code":
            if ch == "/" and nxt == "/":
                state = "line_comment"
                i += 2
                continue
            if ch == "/" and nxt == "*":
                block_comment_depth = 1
                state = "block_comment"
                i += 2
                continue
            if source.startswith('"""', i):
                state = "raw_string"
                i += 3
                continue
            if ch == '"':
                state = "string"
                i += 1
                continue
            if ch == "'":
                state = "char"
                i += 1
                continue
            if ch == "{":
                if template_stack:
                    mode, depth = template_stack[-1]
                    template_stack[-1] = (mode, depth + 1)
                keep_char(i)
                i += 1
                continue
            if ch == "}":
                if template_stack:
                    mode, depth = template_stack[-1]
                    if depth == 1:
                        template_stack.pop()
                        state = mode
                        i += 1
                        continue
                    template_stack[-1] = (mode, depth - 1)
                keep_char(i)
                i += 1
                continue
            if ch == "\n":
                keep_newline(i)
            else:
                keep_char(i)
            i += 1
            continue

        if state == "line_comment":
            if ch == "\n":
                keep_newline(i)
                state = "code"
            i += 1
            continue

        if state == "block_comment":
            if ch == "/" and nxt == "*":
                block_comment_depth += 1
                i += 2
                continue
            if ch == "*" and nxt == "/":
                block_comment_depth -= 1
                i += 2
                if block_comment_depth == 0:
                    state = "code"
                continue
            keep_newline(i)
            i += 1
            continue

        if state == "string":
            if ch == "\\":
                if i + 1 < n:
                    keep_newline(i + 1)
                    i += 2
                    continue
                issues.append(f"{rel_path}:{line_num}: dangling escape at EOF inside string literal")
                i += 1
                continue
            if ch == "$" and nxt == "{":
                state = "code"
                i = scan_template_expr_start(i, "string")
                continue
            if ch == '"':
                state = "code"
                i += 1
                continue
            if ch == "\n":
                issues.append(f"{rel_path}:{line_num}: unterminated double-quoted string literal")
                keep_newline(i)
                state = "code"
                i += 1
                continue
            i += 1
            continue

        if state == "raw_string":
            if ch == "$" and nxt == "{":
                state = "code"
                i = scan_template_expr_start(i, "raw_string")
                continue
            if source.startswith('"""', i):
                # Consume run of 3+ quotes (Kotlin permits extra quotes before closing delimiter).
                j = i
                while j < n and source[j] == '"':
                    j += 1
                state = "code"
                i = j
                continue
            keep_newline(i)
            i += 1
            continue

        if state == "char":
            if ch == "\\":
                if i + 1 < n:
                    keep_newline(i + 1)
                    i += 2
                    continue
                issues.append(f"{rel_path}:{line_num}: dangling escape at EOF inside char literal")
                i += 1
                continue
            if ch == "'":
                state = "code"
                i += 1
                continue
            if ch == "\n":
                issues.append(f"{rel_path}:{line_num}: unterminated char literal")
                keep_newline(i)
                state = "code"
                i += 1
                continue
            i += 1
            continue

    if state == "block_comment":
        issues.append(f"{rel_path}:{line_num}: unterminated block comment at EOF")
    elif state in ("string", "raw_string"):
        issues.append(f"{rel_path}:{line_num}: unterminated {state} at EOF")
    elif state == "char":
        issues.append(f"{rel_path}:{line_num}: unterminated char literal at EOF")
    if template_stack:
        issues.append(f"{rel_path}:{line_num}: unclosed string template expression at EOF")

    return LexResult(masked_code="".join(out), issues=issues)


_TOKEN_RE = re.compile(
    r"""
    (?P<ann>@[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)*)
    | (?P<backtick>`[^`\n]+`)
    | (?P<ident>[A-Za-z_][A-Za-z0-9_]*)
    | (?P<lbrace>\{)
    | (?P<rbrace>\})
    | (?P<lparen>\()
    | (?P<rparen>\))
    | (?P<dot>\.)
    | (?P<semi>;)
    """,
    re.VERBOSE,
)


def _line_of_offset(text: str, offset: int) -> int:
    return text.count("\n", 0, offset) + 1


def _skip_paren_group(tokens: list[tuple[str, str, int]], idx: int) -> tuple[int, str]:
    """Skip balanced (...) starting at tokens[idx] == ('lparen', ...). Returns (next_idx, raw_inner)."""
    depth = 0
    parts: list[str] = []
    i = idx
    while i < len(tokens):
        kind, val, _ = tokens[i]
        if kind == "lparen":
            depth += 1
            if depth > 1:
                parts.append(val)
        elif kind == "rparen":
            depth -= 1
            if depth == 0:
                return i + 1, " ".join(parts)
            parts.append(val)
        else:
            parts.append(val)
        i += 1
    return i, " ".join(parts)


def parse_kotlin_test_file(
    path: pathlib.Path,
    rel_path: str,
) -> tuple[list[SourceTestMethod], list[str], FileHashRecord]:
    file_hash, size_bytes = sha256_file(path)
    hash_record = FileHashRecord(path=rel_path, sha256=file_hash, size_bytes=size_bytes)
    raw = path.read_text(encoding="utf-8")
    lex = mask_kotlin_comments_and_literals(raw, rel_path)
    issues = list(lex.issues)
    masked = lex.masked_code

    tokens: list[tuple[str, str, int]] = [
        (m.lastgroup or "", m.group(0), m.start()) for m in _TOKEN_RE.finditer(masked)
    ]

    # Check package & suspicious imports/aliases on masked text (line-based is reliable after masking).
    package_name = ""
    for line_no, line in enumerate(masked.splitlines(), start=1):
        pkg_match = re.match(r"^\s*package\s+([A-Za-z_][A-Za-z0-9_.]*)\s*;?\s*$", line)
        if pkg_match:
            package_name = pkg_match.group(1)
            continue
        alias_match = re.match(
            r"^\s*import\s+([A-Za-z_][A-Za-z0-9_.]*)\s+as\s+([A-Za-z_][A-Za-z0-9_]*)\s*;?\s*$",
            line,
        )
        if alias_match:
            target, alias = alias_match.group(1), alias_match.group(2)
            if target.endswith(".Test") or target.endswith(".Ignore") or alias in ("Test", "Ignore"):
                issues.append(
                    f"{rel_path}:{line_no}: unsupported import alias '{target} as {alias}' may alter annotation resolution"
                )
        ta_match = re.match(r"^\s*(?:public|internal|private)?\s*typealias\s+(Test|Ignore)\b", line)
        if ta_match:
            issues.append(f"{rel_path}:{line_no}: unsupported typealias for '{ta_match.group(1)}'")

    methods: list[SourceTestMethod] = []
    # Track brace scopes: each entry is either None (non-class block) or dict describing a class scope.
    brace_stack: list[dict[str, Any] | None] = []
    pending_anns: list[tuple[str, int, str]] = []  # (name_without_at, line, arg_text)
    pending_class: dict[str, Any] | None = None
    classes_with_tests: list[str] = []
    brace_depth = 0
    i = 0
    n_tok = len(tokens)

    while i < n_tok:
        kind, val, offset = tokens[i]
        line_no = _line_of_offset(masked, offset)

        if kind == "ann":
            ann_name = val[1:]
            arg_text = ""
            j = i + 1
            if j < n_tok and tokens[j][0] == "lparen":
                j, arg_text = _skip_paren_group(tokens, j)
            if ann_name == "RunWith" and "Parameterized" in arg_text:
                issues.append(
                    f"{rel_path}:{line_no}: unsupported @RunWith(Parameterized...) runner may expand test counts dynamically"
                )
            elif ann_name == "RunWith" and "Enclosed" in arg_text:
                issues.append(
                    f"{rel_path}:{line_no}: unsupported @RunWith(Enclosed...) runner"
                )
            elif ann_name in UNSUPPORTED_ANNOTATION_NAMES:
                issues.append(f"{rel_path}:{line_no}: unsupported test annotation @{ann_name}")
            pending_anns.append((ann_name, line_no, arg_text))
            i = j
            continue

        if kind == "ident" and val in MODIFIER_KEYWORDS:
            # Keep pending_anns attached across modifiers leading to class/fun.
            i += 1
            continue

        if kind == "ident" and val in ("class", "object"):
            if i + 1 < n_tok and tokens[i + 1][0] in ("ident", "backtick"):
                cls_name = tokens[i + 1][1].strip("`")
                class_ignored = any(a[0] in IGNORE_ANNOTATION_NAMES for a in pending_anns)
                if any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns):
                    issues.append(f"{rel_path}:{line_no}: @Test annotation attached to {val} '{cls_name}' instead of fun")
                enclosing_classes = [b for b in brace_stack if b is not None]
                fq_cls = f"{package_name}.{cls_name}" if package_name else cls_name
                if enclosing_classes:
                    parent = enclosing_classes[-1]
                    fq_cls = f"{parent['fq_name']}${cls_name}"
                pending_class = {
                    "name": cls_name,
                    "fq_name": fq_cls,
                    "ignored": class_ignored or (enclosing_classes[-1]["ignored"] if enclosing_classes else False),
                    "is_nested": bool(enclosing_classes),
                    "is_object": val == "object",
                    "line": line_no,
                }
                pending_anns.clear()
                i += 2
                continue
            pending_anns.clear()
            i += 1
            continue

        if kind == "ident" and val == "fun":
            # Scan optional receiver type / generics until method name before '('.
            j = i + 1
            func_name = None
            while j < n_tok:
                tk_k, tk_v, _ = tokens[j]
                if tk_k == "lparen":
                    break
                if tk_k == "lbrace" or tk_k == "semi":
                    break
                if tk_k in ("ident", "backtick"):
                    func_name = tk_v.strip("`")
                j += 1

            has_test = any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns)
            has_ignore = any(a[0] in IGNORE_ANNOTATION_NAMES for a in pending_anns)
            if has_test:
                test_line = next(a[1] for a in pending_anns if a[0] in TEST_ANNOTATION_NAMES)
                enclosing_classes = [b for b in brace_stack if b is not None]
                if not func_name:
                    issues.append(f"{rel_path}:{test_line}: @Test attached to fun declaration with unparseable name")
                elif not enclosing_classes:
                    issues.append(f"{rel_path}:{test_line}: @Test fun '{func_name}' is outside any class declaration")
                else:
                    cls_info = enclosing_classes[-1]
                    if cls_info["is_nested"]:
                        issues.append(
                            f"{rel_path}:{test_line}: @Test fun '{func_name}' is inside nested class '{cls_info['fq_name']}'"
                        )
                    if cls_info["ignored"]:
                        issues.append(
                            f"{rel_path}:{test_line}: class-level @Ignore encloses @Test fun '{func_name}' in '{cls_info['fq_name']}'"
                        )
                    if cls_info["fq_name"] not in classes_with_tests:
                        classes_with_tests.append(cls_info["fq_name"])
                    methods.append(
                        SourceTestMethod(
                            suite_name=cls_info["fq_name"],
                            method_name=func_name,
                            file_path=rel_path,
                            line=test_line,
                            ignored=has_ignore or cls_info["ignored"],
                        )
                    )
            pending_anns.clear()
            i = j
            continue

        if kind == "lbrace":
            brace_depth += 1
            brace_stack.append(pending_class)
            pending_class = None
            if any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns):
                tl = next(a[1] for a in pending_anns if a[0] in TEST_ANNOTATION_NAMES)
                issues.append(f"{rel_path}:{tl}: unattached @Test annotation before '{{'")
            pending_anns.clear()
            i += 1
            continue

        if kind == "rbrace":
            if brace_stack:
                brace_stack.pop()
                brace_depth -= 1
            if any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns):
                tl = next(a[1] for a in pending_anns if a[0] in TEST_ANNOTATION_NAMES)
                issues.append(f"{rel_path}:{tl}: unattached @Test annotation before '}}'")
            pending_anns.clear()
            pending_class = None
            i += 1
            continue

        if kind == "semi":
            if any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns):
                tl = next(a[1] for a in pending_anns if a[0] in TEST_ANNOTATION_NAMES)
                issues.append(f"{rel_path}:{tl}: unattached @Test annotation before ';'")
            pending_anns.clear()
            pending_class = None
            i += 1
            continue

        if kind == "lparen":
            i, _ = _skip_paren_group(tokens, i)
            continue

        # Any other token drops unattached annotations unless inside a class header before '{'.
        if pending_anns and not (pending_class is not None):
            if any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns):
                tl = next(a[1] for a in pending_anns if a[0] in TEST_ANNOTATION_NAMES)
                issues.append(
                    f"{rel_path}:{tl}: unattached or ambiguous @Test annotation before token '{val}'"
                )
            pending_anns.clear()
        i += 1

    if pending_anns and any(a[0] in TEST_ANNOTATION_NAMES for a in pending_anns):
        tl = next(a[1] for a in pending_anns if a[0] in TEST_ANNOTATION_NAMES)
        issues.append(f"{rel_path}:{tl}: unattached @Test annotation at EOF")

    if len(classes_with_tests) > 1:
        issues.append(
            f"{rel_path}: multiple classes contain @Test methods: {', '.join(classes_with_tests)}"
        )

    if brace_depth != 0:
        issues.append(f"{rel_path}: unbalanced braces detected (final depth={brace_depth})")

    return methods, issues, hash_record


def _parse_int_attr(elem: ET.Element, attr: str, rel_path: str, issues: list[str]) -> int:
    raw = elem.attrib.get(attr)
    if raw is None:
        return 0
    try:
        return int(raw)
    except ValueError:
        issues.append(f"{rel_path}: non-integer attribute {attr}='{raw}' on <{elem.tag}>")
        return 0


def parse_junit_xml_file(
    path: pathlib.Path,
    rel_path: str,
) -> tuple[list[dict[str, Any]], list[str], FileHashRecord]:
    file_hash, size_bytes = sha256_file(path)
    hash_record = FileHashRecord(path=rel_path, sha256=file_hash, size_bytes=size_bytes)
    issues: list[str] = []
    suites: list[dict[str, Any]] = []

    try:
        tree = ET.parse(path)
    except ET.ParseError as exc:
        issues.append(f"{rel_path}: XML parse error: {exc}")
        return suites, issues, hash_record

    root = tree.getroot()
    if root.tag == "testsuite":
        suite_elems = [root]
    elif root.tag == "testsuites":
        suite_elems = list(root.findall("testsuite"))
        if not suite_elems:
            issues.append(f"{rel_path}: <testsuites> root contains no <testsuite> elements")
    else:
        issues.append(f"{rel_path}: unexpected XML root tag <{root.tag}> (expected testsuite or testsuites)")
        return suites, issues, hash_record

    for suite_el in suite_elems:
        suite_name = suite_el.attrib.get("name", "").strip()
        if not suite_name:
            issues.append(f"{rel_path}: <testsuite> missing 'name' attribute")
        tests_attr = _parse_int_attr(suite_el, "tests", rel_path, issues)
        failures_attr = _parse_int_attr(suite_el, "failures", rel_path, issues)
        errors_attr = _parse_int_attr(suite_el, "errors", rel_path, issues)
        skipped_attr = _parse_int_attr(suite_el, "skipped", rel_path, issues)

        testcase_elems = suite_el.findall("testcase")
        tc_records: list[dict[str, str]] = []
        child_failures = 0
        child_errors = 0
        child_skipped = 0
        for tc_el in testcase_elems:
            tc_class = tc_el.attrib.get("classname", "").strip()
            tc_name = tc_el.attrib.get("name", "").strip()
            if not tc_class or not tc_name:
                issues.append(
                    f"{rel_path}: <testcase> missing classname/name (classname='{tc_class}', name='{tc_name}')"
                )
            if tc_el.find("failure") is not None:
                child_failures += 1
            if tc_el.find("error") is not None:
                child_errors += 1
            if tc_el.find("skipped") is not None:
                child_skipped += 1
            tc_records.append({"classname": tc_class, "name": tc_name})

        if tests_attr != len(testcase_elems):
            issues.append(
                f"{rel_path}: suite '{suite_name}' tests attribute ({tests_attr}) != <testcase> count ({len(testcase_elems)})"
            )
        if failures_attr != child_failures:
            issues.append(
                f"{rel_path}: suite '{suite_name}' failures attribute ({failures_attr}) != <failure> element count ({child_failures})"
            )
        if errors_attr != child_errors:
            issues.append(
                f"{rel_path}: suite '{suite_name}' errors attribute ({errors_attr}) != <error> element count ({child_errors})"
            )
        if skipped_attr != child_skipped:
            issues.append(
                f"{rel_path}: suite '{suite_name}' skipped attribute ({skipped_attr}) != <skipped> element count ({child_skipped})"
            )

        suites.append(
            {
                "file": rel_path,
                "name": suite_name,
                "tests_attr": tests_attr,
                "testcase_count": len(testcase_elems),
                "failures": failures_attr,
                "errors": errors_attr,
                "skipped": skipped_attr,
                "testcases": tc_records,
            }
        )

    return suites, issues, hash_record


def run_audit(
    root: pathlib.Path,
    source_dir: pathlib.Path,
    xml_dir: pathlib.Path,
    expected: dict[str, int] | None = None,
) -> dict[str, Any]:
    errors: list[str] = []
    ambiguities: list[str] = []

    if not source_dir.is_dir():
        errors.append(f"Source directory does not exist: {relative_posix(source_dir, root)}")
    if not xml_dir.is_dir():
        errors.append(f"XML directory does not exist: {relative_posix(xml_dir, root)}")

    source_files = sorted(p for p in source_dir.rglob("*.kt") if p.is_file()) if source_dir.is_dir() else []
    xml_files = sorted(p for p in xml_dir.glob("TEST-*.xml") if p.is_file()) if xml_dir.is_dir() else []

    source_hashes: list[FileHashRecord] = []
    source_methods: list[SourceTestMethod] = []
    source_counts_by_suite: dict[str, int] = {}
    duplicate_source_methods: list[str] = []
    seen_source_ids: dict[tuple[str, str], str] = {}

    for sf in source_files:
        rel = relative_posix(sf, root)
        methods, file_issues, hash_rec = parse_kotlin_test_file(sf, rel)
        source_hashes.append(hash_rec)
        ambiguities.extend(file_issues)
        for m in methods:
            key = (m.suite_name, m.method_name)
            if key in seen_source_ids:
                duplicate_source_methods.append(
                    f"{m.suite_name}#{m.method_name} ({seen_source_ids[key]} and {rel}:{m.line})"
                )
            else:
                seen_source_ids[key] = f"{rel}:{m.line}"
            source_methods.append(m)
            if not m.ignored:
                source_counts_by_suite[m.suite_name] = source_counts_by_suite.get(m.suite_name, 0) + 1

    xml_hashes: list[FileHashRecord] = []
    xml_suites: list[dict[str, Any]] = []
    seen_xml_suite_names: dict[str, str] = {}
    duplicate_xml_suites: list[str] = []
    seen_xml_testcases: dict[tuple[str, str], str] = {}
    duplicate_xml_testcases: list[str] = []
    xml_counts_by_suite: dict[str, int] = {}

    total_xml_test_cases = 0
    total_xml_tests_attr = 0
    total_failures = 0
    total_errors = 0
    total_skipped = 0

    for xf in xml_files:
        rel = relative_posix(xf, root)
        suites, file_issues, hash_rec = parse_junit_xml_file(xf, rel)
        xml_hashes.append(hash_rec)
        errors.extend(file_issues)
        for suite in suites:
            sname = suite["name"]
            if sname:
                if sname in seen_xml_suite_names:
                    duplicate_xml_suites.append(f"{sname} ({seen_xml_suite_names[sname]} and {rel})")
                else:
                    seen_xml_suite_names[sname] = rel
            xml_suites.append(suite)
            total_xml_test_cases += suite["testcase_count"]
            total_xml_tests_attr += suite["tests_attr"]
            total_failures += suite["failures"]
            total_errors += suite["errors"]
            total_skipped += suite["skipped"]
            xml_counts_by_suite[sname] = xml_counts_by_suite.get(sname, 0) + suite["testcase_count"]
            for tc in suite["testcases"]:
                tc_key = (tc["classname"], tc["name"])
                if tc_key in seen_xml_testcases:
                    duplicate_xml_testcases.append(
                        f"{tc['classname']}#{tc['name']} ({seen_xml_testcases[tc_key]} and {rel})"
                    )
                else:
                    seen_xml_testcases[tc_key] = rel

    active_source_ids = {(m.suite_name, m.method_name) for m in source_methods if not m.ignored}
    ignored_source_ids = {(m.suite_name, m.method_name) for m in source_methods if m.ignored}
    xml_ids = set(seen_xml_testcases.keys())

    source_only_methods = sorted(f"{s}#{m}" for (s, m) in (active_source_ids - xml_ids))
    xml_only_methods = sorted(f"{s}#{m}" for (s, m) in (xml_ids - active_source_ids - ignored_source_ids))

    source_suite_set = set(source_counts_by_suite.keys())
    xml_suite_set = set(xml_counts_by_suite.keys())
    source_only_suites = sorted(source_suite_set - xml_suite_set)
    xml_only_suites = sorted(xml_suite_set - source_suite_set)

    suite_count_mismatches = []
    for sname in sorted(source_suite_set & xml_suite_set):
        if source_counts_by_suite[sname] != xml_counts_by_suite[sname]:
            suite_count_mismatches.append(
                {
                    "suite": sname,
                    "source_active_tests": source_counts_by_suite[sname],
                    "xml_test_cases": xml_counts_by_suite[sname],
                }
            )

    active_count = len([m for m in source_methods if not m.ignored])
    ignored_count = len([m for m in source_methods if m.ignored])

    actual_summary = {
        "kotlin_test_files": len(source_files),
        "active_test_annotations": active_count,
        "ignored_test_annotations": ignored_count,
        "total_test_annotations": len(source_methods),
        "xml_suite_files": len(xml_files),
        "xml_suites": len(xml_suites),
        "xml_tests_attr_total": total_xml_tests_attr,
        "xml_test_cases": total_xml_test_cases,
        "failures": total_failures,
        "errors": total_errors,
        "skipped": total_skipped,
    }

    checks: dict[str, dict[str, Any]] = {
        "inputs_present": {
            "passed": bool(source_files) and bool(xml_files) and not errors,
            "detail": f"source_files={len(source_files)}, xml_files={len(xml_files)}, xml_parse_or_schema_errors={len(errors)}",
        },
        "source_parser_unambiguous": {
            "passed": len(ambiguities) == 0,
            "detail": f"ambiguities={len(ambiguities)}",
        },
        "no_duplicate_source_methods": {
            "passed": len(duplicate_source_methods) == 0,
            "detail": f"duplicates={len(duplicate_source_methods)}",
        },
        "no_duplicate_xml_suites": {
            "passed": len(duplicate_xml_suites) == 0,
            "detail": f"duplicates={len(duplicate_xml_suites)}",
        },
        "no_duplicate_xml_testcases": {
            "passed": len(duplicate_xml_testcases) == 0,
            "detail": f"duplicates={len(duplicate_xml_testcases)}",
        },
        "source_active_matches_xml_cases": {
            "passed": (
                active_count == total_xml_test_cases
                and not source_only_methods
                and not xml_only_methods
                and not source_only_suites
                and not xml_only_suites
                and not suite_count_mismatches
            ),
            "detail": (
                f"source_active={active_count}, xml_test_cases={total_xml_test_cases}, "
                f"source_only_methods={len(source_only_methods)}, xml_only_methods={len(xml_only_methods)}, "
                f"source_only_suites={len(source_only_suites)}, xml_only_suites={len(xml_only_suites)}"
            ),
        },
        "zero_failures_errors_skipped": {
            "passed": total_failures == 0 and total_errors == 0 and total_skipped == 0,
            "detail": f"failures={total_failures}, errors={total_errors}, skipped={total_skipped}",
        },
    }

    expected_comparison: dict[str, Any] | None = None
    if expected:
        mismatches: list[dict[str, Any]] = []
        for key, exp_val in sorted(expected.items()):
            act_val = actual_summary[key]
            if act_val != exp_val:
                mismatches.append({"metric": key, "expected": exp_val, "actual": act_val})
        expected_comparison = {
            "expected": expected,
            "matches_all": len(mismatches) == 0,
            "mismatches": mismatches,
        }
        checks["matches_expected_baseline"] = {
            "passed": len(mismatches) == 0,
            "detail": f"mismatches={len(mismatches)}",
        }

    overall_pass = all(c["passed"] for c in checks.values())

    all_hashes = source_hashes + xml_hashes
    suite_breakdown = [
        {
            "suite": sname,
            "source_active_tests": source_counts_by_suite.get(sname, 0),
            "xml_test_cases": xml_counts_by_suite.get(sname, 0),
        }
        for sname in sorted(source_suite_set | xml_suite_set)
    ]

    return {
        "tool": {
            "name": "test_inventory_audit.py",
            "version": TOOL_VERSION,
            "python": sys.version.split()[0],
            "stdlib_only": True,
            "offline": True,
        },
        "timestamp_utc": dt.datetime.now(dt.timezone.utc).isoformat(),
        "paths": {
            "project_root": str(root.resolve()),
            "source_dir": relative_posix(source_dir, root),
            "xml_dir": relative_posix(xml_dir, root),
        },
        "result": "PASS" if overall_pass else "FAIL",
        "actual": actual_summary,
        "expected_baseline_comparison": expected_comparison,
        "checks": checks,
        "discrepancies": {
            "xml_errors_or_schema_issues": errors,
            "source_ambiguities": ambiguities,
            "duplicate_source_methods": duplicate_source_methods,
            "duplicate_xml_suites": duplicate_xml_suites,
            "duplicate_xml_testcases": duplicate_xml_testcases,
            "source_only_suites": source_only_suites,
            "xml_only_suites": xml_only_suites,
            "source_only_methods": source_only_methods,
            "xml_only_methods": xml_only_methods,
            "suite_count_mismatches": suite_count_mismatches,
        },
        "input_digests": {
            "source_inventory_sha256": aggregate_sha256(source_hashes),
            "xml_inventory_sha256": aggregate_sha256(xml_hashes),
            "combined_inputs_sha256": aggregate_sha256(all_hashes),
            "source_files": [dataclasses.asdict(r) for r in source_hashes],
            "xml_files": [dataclasses.asdict(r) for r in xml_hashes],
        },
        "suites": suite_breakdown,
        "methodology": METHODOLOGY_NOTES,
        "historical_notes": [
            (
                "Historical R7G.1 claim of 660 tests remains UNVERIFIED; original "
                "R7G.1 artifacts are unavailable and this report does not substantiate "
                "or disprove that historical figure."
            )
        ],
    }


def format_summary(report: dict[str, Any]) -> str:
    act = report["actual"]
    dig = report["input_digests"]
    lines = [
        f"FIELDLAB Test Inventory Audit — RESULT: {report['result']}",
        f"Timestamp (UTC): {report['timestamp_utc']}",
        f"Source dir: {report['paths']['source_dir']}",
        f"XML dir:    {report['paths']['xml_dir']}",
        "",
        "Actual counts (computed from inspected files):",
        f"  Kotlin test files:         {act['kotlin_test_files']}",
        f"  Active @Test annotations:  {act['active_test_annotations']}",
        f"  Ignored @Test annotations: {act['ignored_test_annotations']}",
        f"  XML suite files:           {act['xml_suite_files']}",
        f"  XML test cases:            {act['xml_test_cases']}",
        f"  Failures / Errors / Skip:  {act['failures']} / {act['errors']} / {act['skipped']}",
        "",
        "Input SHA-256 digests:",
        f"  Source inventory: {dig['source_inventory_sha256']}",
        f"  XML inventory:    {dig['xml_inventory_sha256']}",
        f"  Combined inputs:  {dig['combined_inputs_sha256']}",
        "",
        "Checks:",
    ]
    for name, check in report["checks"].items():
        status = "PASS" if check["passed"] else "FAIL"
        lines.append(f"  [{status}] {name}: {check['detail']}")

    exp = report["expected_baseline_comparison"]
    if exp is not None:
        lines.append("")
        lines.append("Expected baseline comparison (supplied via CLI):")
        if exp["matches_all"]:
            lines.append("  All supplied expected counts match actuals.")
        else:
            for mm in exp["mismatches"]:
                lines.append(f"  MISMATCH {mm['metric']}: expected={mm['expected']} actual={mm['actual']}")

    disc = report["discrepancies"]
    non_empty = [(k, v) for k, v in disc.items() if v]
    if non_empty:
        lines.append("")
        lines.append("Discrepancies / ambiguities:")
        for k, items in non_empty:
            lines.append(f"  {k} ({len(items)}):")
            for item in items[:20]:
                lines.append(f"    - {item}")
            if len(items) > 20:
                lines.append(f"    ... ({len(items) - 20} more)")

    lines.append("")
    lines.append("Historical note: R7G.1 reported 660 tests remains UNVERIFIED (no original artifacts).")
    return "\n".join(lines)


def build_arg_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Offline Kotlin/JUnit test-inventory audit helper (stdlib only)."
    )
    parser.add_argument("--root", type=pathlib.Path, default=pathlib.Path("."), help="Project root path.")
    parser.add_argument(
        "--source-dir",
        type=pathlib.Path,
        default=pathlib.Path("app/src/test"),
        help="Kotlin unit-test source directory (relative to --root or absolute).",
    )
    parser.add_argument(
        "--xml-dir",
        type=pathlib.Path,
        default=pathlib.Path("app/build/test-results/testDebugUnitTest"),
        help="JUnit XML results directory (relative to --root or absolute).",
    )
    parser.add_argument(
        "--json-out",
        type=pathlib.Path,
        default=None,
        help="Optional output path for the machine-readable JSON report.",
    )
    parser.add_argument(
        "--format",
        choices=("text", "json"),
        default="text",
        help="Stdout format (default: text).",
    )
    parser.add_argument("--expect-source-files", type=int, default=None)
    parser.add_argument("--expect-active-tests", type=int, default=None)
    parser.add_argument("--expect-ignored-tests", type=int, default=None)
    parser.add_argument("--expect-xml-suite-files", type=int, default=None)
    parser.add_argument("--expect-xml-test-cases", type=int, default=None)
    parser.add_argument("--expect-failures", type=int, default=None)
    parser.add_argument("--expect-errors", type=int, default=None)
    parser.add_argument("--expect-skipped", type=int, default=None)
    return parser


def resolve_path(root: pathlib.Path, target: pathlib.Path) -> pathlib.Path:
    return target if target.is_absolute() else (root / target)


def main(argv: list[str] | None = None) -> int:
    args = build_arg_parser().parse_args(argv)
    root = args.root.resolve()
    source_dir = resolve_path(root, args.source_dir)
    xml_dir = resolve_path(root, args.xml_dir)

    expected_map: dict[str, int] = {}
    cli_to_metric = {
        "expect_source_files": "kotlin_test_files",
        "expect_active_tests": "active_test_annotations",
        "expect_ignored_tests": "ignored_test_annotations",
        "expect_xml_suite_files": "xml_suite_files",
        "expect_xml_test_cases": "xml_test_cases",
        "expect_failures": "failures",
        "expect_errors": "errors",
        "expect_skipped": "skipped",
    }
    for cli_attr, metric_key in cli_to_metric.items():
        val = getattr(args, cli_attr)
        if val is not None:
            expected_map[metric_key] = val

    report = run_audit(
        root=root,
        source_dir=source_dir,
        xml_dir=xml_dir,
        expected=expected_map or None,
    )

    if args.json_out is not None:
        json_path = resolve_path(root, args.json_out)
        json_path.parent.mkdir(parents=True, exist_ok=True)
        json_path.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    if args.format == "json":
        print(json.dumps(report, indent=2, sort_keys=True))
    else:
        print(format_summary(report))

    return 0 if report["result"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())
