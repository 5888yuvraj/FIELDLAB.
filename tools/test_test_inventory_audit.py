#!/usr/bin/env python3
"""Synthetic unit tests for tools/test_inventory_audit.py using temporary fixtures only."""

from __future__ import annotations

import pathlib
import tempfile
import unittest

import test_inventory_audit as audit


def _write(path: pathlib.Path, content: str) -> pathlib.Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return path


class TestInventoryAuditSyntheticTest(unittest.TestCase):
    def _create_temp_project(self) -> tuple[tempfile.TemporaryDirectory[str], pathlib.Path, pathlib.Path, pathlib.Path]:
        tmp = tempfile.TemporaryDirectory()
        root = pathlib.Path(tmp.name)
        src = root / "app/src/test"
        xml = root / "app/build/test-results/testDebugUnitTest"
        src.mkdir(parents=True)
        xml.mkdir(parents=True)
        return tmp, root, src, xml

    def test_excludes_comments_nested_block_comments_strings_templates_and_chars(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/CleanTest.kt",
                '''package com.example

// @Test fun fakeLineComment() {}
/*
  @Test fun fakeBlock() {}
  /* nested @Test fun fakeNested() {} */
  still inside outer comment @Test fun fakeOuter() {}
*/
class CleanTest {
  private val s1 = "@Test fun fakeString() {}"
  private val s2 = """
    @Test fun fakeRawString() {}
    nested quote "" and ${"@Test fun fakeTemplate() {}"}
  """
  private val c1 = '@'

  @Test
  fun realOne() {}

  @org.junit.Test
  fun `real with spaces`() {}

  @Ignore("skip me")
  @Test
  fun ignoredOne() {}
}
''',
            )
            _write(
                xml / "TEST-com.example.CleanTest.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.CleanTest" tests="2" skipped="0" failures="0" errors="0">
  <testcase name="realOne" classname="com.example.CleanTest" time="0.0"/>
  <testcase name="real with spaces" classname="com.example.CleanTest" time="0.0"/>
</testsuite>
""",
            )
            report = audit.run_audit(root, src, xml)
            self.assertEqual("PASS", report["result"], report)
            self.assertEqual(2, report["actual"]["active_test_annotations"])
            self.assertEqual(1, report["actual"]["ignored_test_annotations"])
            self.assertEqual(2, report["actual"]["xml_test_cases"])
        finally:
            tmp.cleanup()

    def test_detects_source_only_and_xml_only_mismatch(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/MismatchTest.kt",
                """package com.example
class MismatchTest {
  @Test fun present() {}
  @Test fun missingFromXml() {}
}
""",
            )
            _write(
                xml / "TEST-com.example.MismatchTest.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.MismatchTest" tests="2" skipped="0" failures="0" errors="0">
  <testcase name="present" classname="com.example.MismatchTest" time="0.0"/>
  <testcase name="ghostInXml" classname="com.example.MismatchTest" time="0.0"/>
</testsuite>
""",
            )
            report = audit.run_audit(root, src, xml)
            self.assertEqual("FAIL", report["result"])
            self.assertFalse(report["checks"]["source_active_matches_xml_cases"]["passed"])
            self.assertEqual(["com.example.MismatchTest#missingFromXml"], report["discrepancies"]["source_only_methods"])
            self.assertEqual(["com.example.MismatchTest#ghostInXml"], report["discrepancies"]["xml_only_methods"])
        finally:
            tmp.cleanup()

    def test_detects_duplicate_xml_suite_and_testcase_identities(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/DupTest.kt",
                """package com.example
class DupTest {
  @Test fun a() {}
}
""",
            )
            xml_body = """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.DupTest" tests="1" skipped="0" failures="0" errors="0">
  <testcase name="a" classname="com.example.DupTest" time="0.0"/>
</testsuite>
"""
            _write(xml / "TEST-com.example.DupTest.xml", xml_body)
            _write(xml / "TEST-com.example.DupTest-copy.xml", xml_body)
            report = audit.run_audit(root, src, xml)
            self.assertEqual("FAIL", report["result"])
            self.assertFalse(report["checks"]["no_duplicate_xml_suites"]["passed"])
            self.assertFalse(report["checks"]["no_duplicate_xml_testcases"]["passed"])
        finally:
            tmp.cleanup()

    def test_detects_xml_attribute_vs_element_mismatch_and_failure_counts(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/FailTest.kt",
                """package com.example
class FailTest {
  @Test fun broken() {}
}
""",
            )
            _write(
                xml / "TEST-com.example.FailTest.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.FailTest" tests="5" skipped="0" failures="0" errors="0">
  <testcase name="broken" classname="com.example.FailTest" time="0.0">
    <failure message="boom"/>
  </testcase>
</testsuite>
""",
            )
            report = audit.run_audit(root, src, xml)
            self.assertEqual("FAIL", report["result"])
            self.assertFalse(report["checks"]["inputs_present"]["passed"])
            self.assertTrue(len(report["discrepancies"]["xml_errors_or_schema_issues"]) >= 2)
        finally:
            tmp.cleanup()

    def test_fails_closed_on_malformed_xml_and_unterminated_comment(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/BrokenTest.kt",
                """package com.example
/* unterminated block comment
class BrokenTest {
  @Test fun a() {}
}
""",
            )
            _write(xml / "TEST-com.example.BrokenTest.xml", "<testsuite><broken")
            report = audit.run_audit(root, src, xml)
            self.assertEqual("FAIL", report["result"])
            self.assertFalse(report["checks"]["source_parser_unambiguous"]["passed"])
            self.assertFalse(report["checks"]["inputs_present"]["passed"])
        finally:
            tmp.cleanup()

    def test_fails_closed_on_import_alias_and_parameterized_runner(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/AliasTest.kt",
                """package com.example
import org.junit.Test as JTest
@RunWith(Parameterized::class)
class AliasTest {
  @Test fun a() {}
}
""",
            )
            _write(
                xml / "TEST-com.example.AliasTest.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.AliasTest" tests="1" skipped="0" failures="0" errors="0">
  <testcase name="a" classname="com.example.AliasTest" time="0.0"/>
</testsuite>
""",
            )
            report = audit.run_audit(root, src, xml)
            self.assertEqual("FAIL", report["result"])
            self.assertFalse(report["checks"]["source_parser_unambiguous"]["passed"])
            self.assertTrue(any("import alias" in m for m in report["discrepancies"]["source_ambiguities"]))
            self.assertTrue(any("Parameterized" in m for m in report["discrepancies"]["source_ambiguities"]))
        finally:
            tmp.cleanup()

    def test_expected_baseline_mismatch_fails_separately_from_actuals(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/BaseTest.kt",
                """package com.example
class BaseTest {
  @Test fun one() {}
}
""",
            )
            _write(
                xml / "TEST-com.example.BaseTest.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.BaseTest" tests="1" skipped="0" failures="0" errors="0">
  <testcase name="one" classname="com.example.BaseTest" time="0.0"/>
</testsuite>
""",
            )
            report = audit.run_audit(
                root,
                src,
                xml,
                expected={"active_test_annotations": 660, "xml_test_cases": 1},
            )
            self.assertEqual("FAIL", report["result"])
            self.assertEqual(1, report["actual"]["active_test_annotations"])
            self.assertFalse(report["expected_baseline_comparison"]["matches_all"])
            self.assertEqual(
                [{"metric": "active_test_annotations", "expected": 660, "actual": 1}],
                report["expected_baseline_comparison"]["mismatches"],
            )
        finally:
            tmp.cleanup()

    def test_repeatability_produces_identical_counts_and_hashes(self) -> None:
        tmp, root, src, xml = self._create_temp_project()
        try:
            _write(
                src / "com/example/StableTest.kt",
                """package com.example
class StableTest {
  @Test fun one() {}
}
""",
            )
            _write(
                xml / "TEST-com.example.StableTest.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="com.example.StableTest" tests="1" skipped="0" failures="0" errors="0">
  <testcase name="one" classname="com.example.StableTest" time="0.0"/>
</testsuite>
""",
            )
            r1 = audit.run_audit(root, src, xml)
            r2 = audit.run_audit(root, src, xml)
            self.assertEqual("PASS", r1["result"])
            self.assertEqual("PASS", r2["result"])
            self.assertEqual(r1["actual"], r2["actual"])
            self.assertEqual(r1["input_digests"], r2["input_digests"])
        finally:
            tmp.cleanup()


if __name__ == "__main__":
    unittest.main()
