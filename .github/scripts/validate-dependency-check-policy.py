#!/usr/bin/env python3
"""Fail closed on dependency-check suppressions and verify approved High exceptions."""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path


MAX_EXCEPTION_DAYS = 30
REQUIRED_NOTE_FIELDS = (
    "exception type",
    "service owner approval",
    "security owner approval",
    "tracking issue",
    "rationale",
    "reachability",
    "compensating controls",
)
CVSS_TAGS = {"cvssV2": "score", "cvssV3": "baseScore", "cvssV4": "baseScore"}


def name(element: ET.Element) -> str:
    return element.tag.rsplit("}", 1)[-1]


def direct(element: ET.Element, child_name: str) -> list[ET.Element]:
    return [child for child in list(element) if name(child) == child_name]


def one_text(element: ET.Element, child_name: str) -> str | None:
    found = direct(element, child_name)
    return found[0].text.strip() if len(found) == 1 and found[0].text else None


def parse_notes(suppression: ET.Element) -> dict[str, str]:
    raw = one_text(suppression, "notes")
    if raw is None:
        raise ValueError("each High exception must include approval and risk notes")
    fields: dict[str, str] = {}
    for line in raw.splitlines():
        if ":" not in line:
            continue
        key, value = line.split(":", 1)
        fields[key.strip().lower()] = value.strip()
    missing = [key for key in REQUIRED_NOTE_FIELDS if not fields.get(key)]
    if missing:
        raise ValueError("exception notes are missing: " + ", ".join(missing))
    if fields["exception type"].lower() != "high-risk exception":
        raise ValueError("only explicitly classified High-risk exceptions are allowed")
    return fields


def validate_suppressions(path: Path, today: dt.date | None = None) -> list[dict[str, str]]:
    today = today or dt.date.today()
    try:
        root = ET.parse(path).getroot()
    except (OSError, ET.ParseError) as error:
        raise ValueError(f"cannot read dependency suppression file {path}: {error}") from error
    if name(root) != "suppressions":
        raise ValueError("dependency suppression root must be <suppressions>")

    exceptions: list[dict[str, str]] = []
    seen: set[tuple[str, str]] = set()
    for rule in list(root):
        if name(rule) != "suppress":
            raise ValueError("suppression groups are prohibited; use one exact rule per High exception")

        until = rule.get("until")
        if not until:
            raise ValueError("every High exception must have an expiry date")
        try:
            expiry = dt.date.fromisoformat(until)
        except ValueError as error:
            raise ValueError(f"invalid exception expiry date: {until}") from error
        days = (expiry - today).days
        if not 1 <= days <= MAX_EXCEPTION_DAYS:
            raise ValueError("High exception expiry must be in the future and no more than 30 days away")

        cves = [value.text.strip() for value in direct(rule, "cve") if value.text]
        purls = [value.text.strip() for value in direct(rule, "packageUrl") if value.text]
        cvss_below = [value.text.strip() for value in direct(rule, "cvssBelow") if value.text]
        selectors = [name(child) for child in list(rule) if name(child) != "notes"]
        if len(cves) != 1 or not re.fullmatch(r"CVE-\d{4}-\d+", cves[0]):
            raise ValueError("each High exception must name exactly one CVE")
        if len(purls) != 1 or not purls[0].startswith("pkg:maven/"):
            raise ValueError("each High exception must name one exact Maven package URL")
        if any(char in purls[0] for char in "*?[]{}()|^$\\"):
            raise ValueError("wildcards and regular-expression package selectors are prohibited")
        if selectors.count("cve") != 1 or selectors.count("packageUrl") != 1:
            raise ValueError("each exception must match only its exact package URL and CVE")
        if selectors.count("cvssBelow") != 1 or cvss_below != ["9.0"]:
            raise ValueError("High exceptions must not suppress Critical CVSS scores (9.0 or higher)")
        if len(selectors) != 3:
            raise ValueError("additional suppression selectors are prohibited")

        notes = parse_notes(rule)
        key = (cves[0], purls[0])
        if key in seen:
            raise ValueError(f"duplicate High exception for {cves[0]} and {purls[0]}")
        seen.add(key)
        exceptions.append({
            "cve": cves[0],
            "packageUrl": purls[0],
            "until": until,
            **notes,
        })
    return exceptions


def package_urls(dependency: ET.Element) -> set[str]:
    identifiers = next(iter(direct(dependency, "identifiers")), None)
    if identifiers is None:
        return set()
    result = set()
    for package in direct(identifiers, "package"):
        package_id = one_text(package, "id")
        if package_id and package_id.startswith("pkg:"):
            result.add(package_id)
    return result


def cvss_scores(vulnerability: ET.Element) -> list[float]:
    scores: list[float] = []
    for version, score_tag in CVSS_TAGS.items():
        for record in direct(vulnerability, version):
            raw = one_text(record, score_tag)
            if raw:
                try:
                    scores.append(float(raw))
                except ValueError:
                    pass
    return scores


def is_known_exploited(vulnerability: ET.Element) -> bool:
    return bool(direct(vulnerability, "knownExploitedVulnerability"))


def validate_report(path: Path, exceptions: list[dict[str, str]]) -> None:
    try:
        root = ET.parse(path).getroot()
    except (OSError, ET.ParseError) as error:
        raise ValueError(f"Dependency-Check XML report is missing or invalid: {path}: {error}") from error
    dependencies = next(iter(direct(root, "dependencies")), None)
    if dependencies is None:
        raise ValueError("Dependency-Check report has no dependencies section")

    permitted = {(item["cve"], item["packageUrl"]): item for item in exceptions}
    observed_exceptions: set[tuple[str, str]] = set()
    for dependency in direct(dependencies, "dependency"):
        urls = package_urls(dependency)
        vulnerabilities = next(iter(direct(dependency, "vulnerabilities")), None)
        if vulnerabilities is None:
            continue
        for vulnerability in list(vulnerabilities):
            kind = name(vulnerability)
            if kind not in {"vulnerability", "suppressedVulnerability"}:
                continue
            cve = one_text(vulnerability, "name") or "(unknown CVE)"
            scores = cvss_scores(vulnerability)
            if is_known_exploited(vulnerability):
                raise ValueError(f"known-exploited vulnerability blocks verification: {cve}")
            if not scores:
                raise ValueError(f"vulnerability without a usable CVSS score blocks verification: {cve}")
            highest_score = max(scores)

            if kind == "vulnerability":
                if highest_score >= 7.0:
                    raise ValueError(f"unresolved High/Critical vulnerability blocks verification: {cve} (CVSS {highest_score})")
                continue

            if highest_score >= 9.0:
                raise ValueError(f"Critical vulnerability exceptions are prohibited: {cve} (CVSS {highest_score})")
            if highest_score < 7.0:
                raise ValueError(f"only High vulnerabilities can use a risk exception: {cve} (CVSS {highest_score})")
            matches = [(cve, purl) for purl in urls if (cve, purl) in permitted]
            if len(matches) != 1:
                raise ValueError(f"suppressed High finding has no exact approved package/CVE exception: {cve}")
            observed_exceptions.add(matches[0])

    unused = set(permitted) - observed_exceptions
    if unused:
        formatted = ", ".join(f"{cve} ({purl})" for cve, purl in sorted(unused))
        raise ValueError(f"approved exception does not match a current High finding: {formatted}")


def review_api_approvals(exceptions: list[dict[str, str]]) -> None:
    event_name = os.getenv("GITHUB_EVENT_NAME", "")
    if event_name != "pull_request" or not exceptions:
        return

    required_env = ("GITHUB_TOKEN", "GITHUB_REPOSITORY", "GITHUB_EVENT_PATH",
                    "SERVICE_OWNER_LOGINS", "SECURITY_OWNER_LOGINS")
    absent = [key for key in required_env if not os.getenv(key)]
    if absent:
        raise ValueError("High exceptions require configured GitHub review inputs: " + ", ".join(absent))

    try:
        event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        pr = event["pull_request"]
        number = pr["number"]
        head_sha = pr["head"]["sha"]
    except (OSError, ValueError, KeyError, TypeError) as error:
        raise ValueError("cannot identify the pull request head for exception approval checks") from error

    allowed_service = {login.strip().lower().removeprefix("@")
                       for login in os.environ["SERVICE_OWNER_LOGINS"].split(",") if login.strip()}
    allowed_security = {login.strip().lower().removeprefix("@")
                        for login in os.environ["SECURITY_OWNER_LOGINS"].split(",") if login.strip()}
    if not allowed_service or not allowed_security:
        raise ValueError("configure SERVICE_OWNER_LOGINS and SECURITY_OWNER_LOGINS repository variables")

    repo = urllib.parse.quote(os.environ["GITHUB_REPOSITORY"], safe="/")
    url = f"https://api.github.com/repos/{repo}/pulls/{number}/reviews?per_page=100"
    request_headers = {
        "Accept": "application/vnd.github+json",
        "Authorization": f"Bearer {os.environ['GITHUB_TOKEN']}",
        "X-GitHub-Api-Version": "2022-11-28",
    }
    reviews: list[dict] = []
    try:
        while url:
            request = urllib.request.Request(url, headers=request_headers)
            with urllib.request.urlopen(request, timeout=20) as response:
                reviews.extend(json.loads(response.read()))
                link = response.headers.get("Link", "")
            url = ""
            for part in link.split(","):
                if 'rel="next"' in part:
                    url = part[part.find("<") + 1:part.find(">")]
                    break
    except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError, json.JSONDecodeError) as error:
        raise ValueError("could not verify High exception pull-request approvals through GitHub") from error

    latest_by_login: dict[str, dict] = {}
    for review in reviews:
        login = review.get("user", {}).get("login", "").lower()
        if not login:
            continue
        previous = latest_by_login.get(login)
        if previous is None or review.get("submitted_at", "") > previous.get("submitted_at", ""):
            latest_by_login[login] = review

    for exception in exceptions:
        service_login = exception["service owner approval"].removeprefix("@").lower()
        security_login = exception["security owner approval"].removeprefix("@").lower()
        if service_login == security_login:
            raise ValueError("service-owner and security-owner approvals must come from different reviewers")
        if service_login not in allowed_service or security_login not in allowed_security:
            raise ValueError("exception approvers must belong to the configured service/security owner login lists")
        for login, role in ((service_login, "service owner"), (security_login, "security owner")):
            review = latest_by_login.get(login)
            if (review is None or review.get("state") != "APPROVED"
                    or review.get("commit_id") != head_sha):
                raise ValueError(f"High exception lacks a current-head {role} approval from @{login}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--suppressions", required=True, type=Path)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--check-pull-request-approvals", action="store_true")
    args = parser.parse_args()
    try:
        exceptions = validate_suppressions(args.suppressions)
        if args.check_pull_request_approvals:
            review_api_approvals(exceptions)
        if args.report:
            validate_report(args.report, exceptions)
        print(f"Dependency policy verified; approved High exceptions: {len(exceptions)}")
        return 0
    except ValueError as error:
        print(f"Dependency policy failure: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
