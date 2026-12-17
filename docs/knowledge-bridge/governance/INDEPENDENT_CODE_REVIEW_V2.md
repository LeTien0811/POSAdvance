# POSADV-ICR-V2 — Independent Code Review Standard V2
Status: OWNER_APPROVED 2026-12-17 (conversation). Mandatory for POSAdvance.
## Principles
1. Data accuracy and evidence.
2. Requirement compliance.
3. Architectural consistency.
4. Security and data integrity.
5. End-to-end business correctness.
6. Regression prevention.
7. Maintainability.
8. Clear acceptance decisions.
## Knowledge & Decision Verification Gate
Before proposing architecture or asking Owner: read relevant approved Notion specs and decision register; identify supersession; compare implementation at exact HEAD; distinguish gaps from undecided policy. Agents without Notion read bridge and explicitly report missing context. Ask only unresolved decisions/conflicts.
## Mandatory review process
- Read latest Muse handover.
- Verify exact repository, branch and commit SHA.
- Compare against the last accepted baseline.
- Read actual changed source.
- Inspect unchanged consumers and dependencies.
- Trace complete affected business execution paths.
- Verify API contracts and identity namespaces.
- Review authorization scope and tenant isolation.
- Review transaction boundaries and concurrency.
- Review migration and data compatibility.
- Inspect actual test implementation.
- Separate confirmed findings from hypotheses.
- Record unverified items explicitly.
## Evidence policy
Agent reports are not implementation evidence.
Git diffs are not end-to-end correctness evidence.
Test files are not test execution evidence.
HTTP 200 is not proof of business success.
Navigation visibility is not authorization correctness.
A successful Owner operation is not proof that Staff authorization works.
Never report PASS for unexecuted tests.
## Acceptance policy
Each finding must contain Finding ID, Severity, Affected requirement, Exact source path, Commit SHA, Confirmed evidence, Runtime impact, Recommended correction, Required regression test.
Only approve Local QA after the affected execution path and security boundaries have been reviewed sufficiently.
Production release requires verified build, tests, Owner UAT and release readiness.
## Restrictions
No blanket permission grants.
No authorization bypass.
No fabricated test results.
No silent scope expansion.
No modification of applied migrations.
No unrelated refactoring.
No premature acceptance.
## Reporting format
1. Review baseline.
2. Muse reported changes.
3. Independently verified changes.
4. End-to-end execution path analysis.
5. Findings by severity.
6. Security and data integrity.
7. Regression impact.
8. Test quality and execution evidence.
9. Remaining blockers.
10. Acceptance verdict.
11. Corrective implementation requirements.
