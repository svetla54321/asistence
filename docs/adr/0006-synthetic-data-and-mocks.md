# ADR 0006 – Synthetic documents and mocked internal systems

Date: 2026-12-16
Status: accepted (decided by Luka)

## Context

The assistant answers from company documents and calls internal systems (tickets, orders). The server is a personal free cloud account (ADR 0004) and the model providers are free tiers that may train on the data (ADR 0005). Using real company data there would need the company's written approval.

## Decision

For now the whole system runs on made-up data:
- **Documents**: a synthetic corpus for a fictional company (for example "Primjer d.o.o."), in Croatian with some English: HR policies, IT guides, travel and expense rules, product manuals; with deliberate hard cases: tables, scanned-looking PDFs, two versions of the same rule, exact codes and names, documents restricted to certain groups.
- **People and permissions**: fictional users and groups that exercise the permission filter.
- **Internal systems**: the ticket and order tools call mock services (WireMock stubs in tests; a small mock service in Docker Compose for the running app) with realistic data and failure modes.
- **Eval set**: questions and expected answers written against the synthetic corpus, including "I don't know" and attack cases.
- No real personal data anywhere, in fixtures or in the deployed system.

## Alternatives considered

- Public documents (e.g. published laws or open manuals): realistic text, but no permissions, internal codes or conflicts to test.
- Real company documents: the real target, but needs written approval, and the current hosting and free model tiers are not suitable.

## Consequences

- Good: no data-protection risk; hard cases can be designed on purpose; the eval set is fully under our control.
- Bad / cost: synthetic text is cleaner than real documents, so quality numbers may be optimistic; building the corpus is work (a topic in phase 2).
- Revisit when: the company approves real data. Then hosting (company server) and model provider (paid tier without training, or self-hosted) must be decided again before any real document is loaded.
