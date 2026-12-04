# Dependency security gate

Every `verify` build runs OWASP Dependency-Check Maven 13.0.0. It reads the NVD API key only from the `NVD_API_KEY` environment variable. GitHub Actions maps the repository secret of that name into the build step and exits with an explicit error if the secret is missing. Maven also requires a nonblank environment value before running the scanner in `verify`. Do not pass the key as a Maven property or commit it.

The scan fails on CVSS 7.0 or higher, scanner/data-source errors, unused suppression rules, and known-exploited findings. The report validator also blocks unscored findings and known-exploited findings at any score. The Dependency-Check report is written under `backend/target/dependency-check/` in HTML, JSON, SARIF, and XML formats.

## High-risk exceptions

Critical findings (CVSS 9.0 or higher) cannot be excepted. High findings (CVSS 7.0–8.9) block the build unless a temporary exception is added to `backend/config/dependency-check-suppressions.xml`. Each exception must match one exact Maven package URL and one CVE, set `cvssBelow` to `9.0`, and expire 1–30 days from the current date. Broad selectors, suppression groups, unscored findings, and known-exploited findings cannot be excepted.

Each exception's notes must contain these fields:

```text
Exception type: High-risk exception
Service owner approval: @github-login
Security owner approval: @github-login
Tracking issue: ISSUE-123
Rationale: ...
Reachability: ...
Compensating controls: ...
```

The service owner and security owner must be distinct people. On pull requests, CI checks that each named reviewer is in the corresponding repository variable (`SERVICE_OWNER_LOGINS` or `SECURITY_OWNER_LOGINS`) and has an `APPROVED` review on the current PR head. Give the workflow `pull-requests: read`; do not put reviewer access tokens in repository files. After scanning, Maven validates the XML report to confirm each suppressed finding is High and matches its exact approved package/CVE exception.

Exceptions cannot cover authentication, tenant isolation, authorization, cryptography, or known-exploited vulnerabilities. Renewals require a new approval and expiry date; an exception cannot be extended beyond 30 days in one approval.

## Local command

Provide `NVD_API_KEY` from a local secret manager or an ephemeral shell environment, then run:

```sh
cd backend
./mvnw --batch-mode --no-transfer-progress clean verify
```

If `NVD_API_KEY` is unset or invalid, Dependency-Check must fail; do not disable the plugin, analyzers, data updates, or failure thresholds to get a green build.
