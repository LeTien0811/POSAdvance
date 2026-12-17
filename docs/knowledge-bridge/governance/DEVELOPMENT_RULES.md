# Development rules
Sources: [Core business](https://app.notion.com/p/433185022afc808cbae9e177722c3778), [Owner register](https://app.notion.com/p/434185022afc81758b88df84bc065445), [ARCH-01](https://app.notion.com/p/437185022afc81059658db3a88b72083).
- Accuracy, scope, logic, depth, professional clarity in that order.
- Preserve module ownership; public typed APIs or consumer ports, no cross-module internal repository/entity access or direct cross-schema business SQL. JPA for aggregates; justified JDBC/native adapters for projections/locks/batches; avoid N+1.
- Transaction, lock/recheck, idempotency, audit, historical snapshots and versioning where required. No network calls under transactional locks.
- Flyway forward-only; do not edit applied migrations, reset/repair databases, silently alter role history or backfill ambiguous facts.
- No fake KPI, mock provider presented as operational, or fabricated data. Missing readiness fails closed without blocking unrelated modules.
- Keep source work separate from infrastructure/configuration unless explicitly assigned. No merge main, force push or EC2 deployment without Owner authorization. Review exact SHA; commit coherent scoped changes and record actual tests.
- Preserve existing acceptance evidence at its original SHA; never carry PASS forward automatically. Use isolated fixtures; no real money or destructive DB tests.
