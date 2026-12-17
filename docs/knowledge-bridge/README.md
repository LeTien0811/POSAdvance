# POSAdvance Knowledge Bridge — v1
Snapshot: 2026-12-17. Source baseline: 2a560ab0b88c9d72f08b9225052c04832e0431eb. This is a curated, manually maintained bridge for agents without Notion access; not a full export or proof of implementation. Notion remains business authority; latest explicit Owner decisions override conflicting older text. Do not infer approval from a proposal. No personal/customer data, credentials or runtime secrets belong here.

## Start here
- [Agent responsibilities](governance/AGENT_RESPONSIBILITIES.md)
- [Independent Code Review V2](governance/INDEPENDENT_CODE_REVIEW_V2.md)
- [Development rules](governance/DEVELOPMENT_RULES.md)
- [Owner decisions](knowledge/OWNER_DECISIONS.md)
- [Business architecture](knowledge/BUSINESS_ARCHITECTURE.md)
- [Authorization](knowledge/AUTHORIZATION_CONTRACT.md)
- [Workspace](knowledge/WORKSPACE_ARCHITECTURE.md)
- [Module briefs](knowledge/modules/README.md)
- [Current baseline](reviews/CURRENT_BASELINE.md)
- [Open findings](reviews/OPEN_FINDINGS.md)
- [Acceptance register](reviews/ACCEPTANCE_REGISTER.md)

Review existing historical reports in [graduation-final-01](../graduation-final-01) as historical evidence, not current acceptance.

## Sync contract
For every update record source link, decision ID, date, approval status, superseded rule, affected module and source SHA when relevant. A reviewer without Notion must flag missing context rather than invent a decision. Owner or authorized maintainer reconciles with Notion before changes. Do not automatically sync all workspace content. This snapshot is intentionally selective; it does not include every UC or legal research source.

## Gemini review entry point
Read this index and linked governance/knowledge/review files first. Fetch exact QA branch SHA and compare against the reviewed baseline. Independently inspect production source, unchanged consumers and tests. Report evidence and severity using ICR-V2; do not push code or treat this snapshot as a release authorization.
