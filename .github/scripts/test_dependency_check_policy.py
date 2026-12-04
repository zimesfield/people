import datetime as dt
import importlib.util
import tempfile
import unittest
from pathlib import Path


SCRIPT = Path(__file__).with_name("validate-dependency-check-policy.py")
SPEC = importlib.util.spec_from_file_location("dependency_check_policy", SCRIPT)
POLICY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(POLICY)


PURL = "pkg:maven/org.example/library@1.2.3"
CVE = "CVE-2026-12345"
NOTES = """Exception type: High-risk exception
Service owner approval: @service-owner
Security owner approval: @security-owner
Tracking issue: HR-123
Rationale: Temporary compatibility requirement
Reachability: The affected path is reachable only in a restricted administrative operation
Compensating controls: Egress restrictions and monitored access
"""


def suppression_xml(until="2026-12-20", notes=NOTES, package_url=PURL, cve=CVE, cvss_below="9.0"):
    return f'''<suppressions xmlns="https://jeremylong.github.io/DependencyCheck/dependency-suppression.1.4.xsd">
      <suppress until="{until}"><notes>{notes}</notes><packageUrl>{package_url}</packageUrl>
      <cve>{cve}</cve><cvssBelow>{cvss_below}</cvssBelow></suppress>
    </suppressions>'''


def report_xml(score="7.5", suppressed=True, known_exploited=False):
    vulnerability_tag = "suppressedVulnerability" if suppressed else "vulnerability"
    kev = "<knownExploitedVulnerability/>" if known_exploited else ""
    return f'''<analysis><dependencies><dependency>
      <identifiers><package><id>{PURL}</id></package></identifiers>
      <vulnerabilities><{vulnerability_tag}><name>{CVE}</name>{kev}
      <cvssV3><baseScore>{score}</baseScore></cvssV3><description>test</description>
      </{vulnerability_tag}></vulnerabilities>
    </dependency></dependencies></analysis>'''


class DependencyCheckPolicyTests(unittest.TestCase):
    def write_temp(self, content):
        handle = tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", delete=False)
        self.addCleanup(Path(handle.name).unlink, missing_ok=True)
        with handle:
            handle.write(content)
        return Path(handle.name)

    def test_empty_suppression_file_is_valid(self):
        path = self.write_temp('<suppressions/>')
        self.assertEqual([], POLICY.validate_suppressions(path, dt.date(2026, 12, 1)))

    def test_high_exception_with_approval_and_30_day_expiry_is_valid(self):
        path = self.write_temp(suppression_xml(until="2026-12-31"))
        exceptions = POLICY.validate_suppressions(path, dt.date(2026, 12, 1))
        self.assertEqual([(CVE, PURL)], [(entry["cve"], entry["packageUrl"]) for entry in exceptions])

    def test_exception_expiry_beyond_30_days_is_rejected(self):
        path = self.write_temp(suppression_xml(until="2027-01-01"))
        with self.assertRaisesRegex(ValueError, "no more than 30 days"):
            POLICY.validate_suppressions(path, dt.date(2026, 12, 1))

    def test_wildcard_package_exception_is_rejected(self):
        path = self.write_temp(suppression_xml(package_url="pkg:maven/org.example/*@1.2.3"))
        with self.assertRaisesRegex(ValueError, "wildcards"):
            POLICY.validate_suppressions(path, dt.date(2026, 12, 1))

    def test_matching_high_finding_is_accepted(self):
        suppression = self.write_temp(suppression_xml())
        report = self.write_temp(report_xml())
        exceptions = POLICY.validate_suppressions(suppression, dt.date(2026, 12, 1))
        POLICY.validate_report(report, exceptions)

    def test_critical_suppressed_finding_is_rejected(self):
        suppression = self.write_temp(suppression_xml())
        report = self.write_temp(report_xml(score="9.1"))
        exceptions = POLICY.validate_suppressions(suppression, dt.date(2026, 12, 1))
        with self.assertRaisesRegex(ValueError, "Critical vulnerability exceptions"):
            POLICY.validate_report(report, exceptions)

    def test_suppressed_medium_finding_is_not_a_high_exception(self):
        suppression = self.write_temp(suppression_xml())
        report = self.write_temp(report_xml(score="6.9"))
        exceptions = POLICY.validate_suppressions(suppression, dt.date(2026, 12, 1))
        with self.assertRaisesRegex(ValueError, "only High vulnerabilities"):
            POLICY.validate_report(report, exceptions)

    def test_known_exploited_finding_is_rejected_at_any_score(self):
        report = self.write_temp(report_xml(score="4.0", suppressed=False, known_exploited=True))
        with self.assertRaisesRegex(ValueError, "known-exploited"):
            POLICY.validate_report(report, [])

    def test_unresolved_high_finding_is_rejected(self):
        report = self.write_temp(report_xml(score="7.0", suppressed=False))
        with self.assertRaisesRegex(ValueError, "unresolved High/Critical"):
            POLICY.validate_report(report, [])


if __name__ == "__main__":
    unittest.main()
