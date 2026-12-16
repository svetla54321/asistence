# ADR 0004 – Deployment on Oracle Cloud Always Free

Date: 2026-12-16
Status: accepted (decided by Luka)

## Context

The project needs a place to run that costs nothing during learning and the pilot, fits Spring Boot, PostgreSQL with pgvector and a local embedding model, and does not sleep.

## Decision

One Ampere A1 VM on Oracle Cloud Always Free (2 OCPUs, 12 GB RAM at the time of writing) in an EU home region, running Docker Compose: Caddy, the app, PostgreSQL + pgvector, Ollama with `bge-m3`. The chat model is called over the provider API. Releases go through a GitHub environment with the person as required reviewer. Details: `docs/process/deployment.md`.

## Alternatives considered

- Render free web service + Neon free Postgres: no server to manage, but 512 MB RAM, 0.1 CPU and sleeping after inactivity make Spring Boot slow; fine for a demo only.
- Own computer + tunnel: most power, but only up while the computer is on.
- Company server: right place for real internal documents; needs company resources and approval.

## Consequences

- Good: no cost, always on, enough memory for the whole stack, same Compose setup works anywhere.
- Bad / cost: we run the server ourselves (updates, backups, monitoring); Oracle can change the free terms (it halved A1 resources in July 2026) or reclaim idle instances.
- Real company documents are not loaded without written company approval.
- Revisit if: the free limits change again, load tests show 12 GB is not enough, or the company approves real data (then a company server is preferred).
