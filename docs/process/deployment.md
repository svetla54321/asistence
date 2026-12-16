# Deployment: Oracle Cloud Always Free

Decision: ADR 0004. This file is the input for the deployment topics of phase 5 (`/phase 5`); it is a plan, not finished infrastructure. Every number marked *check* must be confirmed against Oracle's current "Always Free Resources" page when the topic is planned, because Oracle has changed the limits before without notice (the A1 allowance was halved in July 2026).

## 1. What we get for free (checked 2026-12-16, *check again*)

- Ampere A1 (Arm) compute: 2 OCPUs and 12 GB RAM in total per tenancy (1,500 OCPU hours and 9,000 GB-hours a month), usable as one VM.
- Block storage: 200 GB in total (boot volumes included, minimum boot volume 47 GB) and five volume backups, in the home region only.
- Object Storage: 20 GiB in total (Standard, Infrequent Access and Archive combined).
- Idle reclamation: Oracle may stop an Always Free instance if, over 7 days, CPU at the 95th percentile, network and (on A1) memory are all under 20 %. A running app with its database and embedding model uses well over 20 % of 12 GB RAM, so it is not idle by that definition. Never run "keep busy" scripts to dodge the rule.
- Home region is chosen once at sign-up and cannot be changed: pick an EU region (data protection), and check that it has A1 capacity.

## 2. Hard rule before real data

Decided (ADR 0006): the system runs on synthetic documents and mocked internal systems. Real company documents and employee questions do not go to this server or to free model tiers (which may train on the data) without written approval from the company. Switching to real data is a new decision.

## 3. Layout on one VM

Ubuntu LTS (arm64), Docker Engine and Docker Compose, everything defined in the repo under `deploy/` (created by the phase 5 topic):

| Service | Image (arm64) | Exposed | Memory budget |
| --- | --- | --- | --- |
| `caddy` reverse proxy, automatic HTTPS | official Caddy image | 80, 443 | 0.1 GB |
| `app` Spring Boot (Java 25) | our image from GHCR | only to Caddy | 3 GB (heap about 2 GB) |
| `db` PostgreSQL + pgvector | official pgvector image (*check* arm64 tag) | no | 3 GB (`shared_buffers` about 1 GB) |
| `ollama` with `bge-m3` for embeddings | official Ollama image | no | 2–3 GB |
| OS, page cache, headroom | | | about 3 GB |

- Chat model over free API tiers (ADR 0005): Mistral as primary, Gemini Flash-Lite as fallback; a local chat model on 2 Arm cores would be too slow. API keys live in a root-only `.env` on the server, never in the repo.
- Caddy for SSE: response buffering off for `/ask` (`flush_interval -1` in the reverse proxy block), read timeout above the app's 2-minute stream timeout.
- Only ports 80 and 443 are open (OCI security list and `ufw`). SSH with keys only, from your IP or over a private network tool; Postgres and Ollama never listen on a public interface.
- Login is required for every page. Until SSO exists (phase 5), use the app's own login plus an IP allowlist in Caddy.

## 4. Release pipeline (CD)

Matches the workflow: the person approves the release.

1. Merge to `main` builds an arm64 image (an Arm GitHub runner if the repo plan offers one, otherwise Docker Buildx with QEMU) and pushes `ghcr.io/<owner>/assistant:<sha>`.
2. A `deploy` job runs in a GitHub environment `production` with **required reviewer: you**. Nothing reaches the server without your approval.
3. The job connects over SSH with a deploy key restricted to one command (a `deploy.sh` on the server) that writes the new tag, runs `docker compose pull && docker compose up -d`, and waits for `/actuator/health/readiness`.
4. Smoke test (testing strategy, layer 12) against the public URL: pages and assets load, login works, one known question gets an answer with a source.
5. Smoke test fails → `deploy.sh rollback` puts the previous tag back and the job fails. Flyway migrations are backwards compatible (expand, then contract), so the previous image runs on the new schema.

## 5. Backups and restore

- Nightly `pg_dump --format=custom`, encrypted (e.g. with restic or age), uploaded to OCI Object Storage (S3-compatible API), keeping 7 daily and 4 weekly copies within the 20 GiB.
- Weekly copy outside Oracle (your own computer or another provider): if the account is suspended, backups inside it are gone too.
- Monthly restore test, automated: restore the latest dump into a throw-away Postgres container and run a row-count and one retrieval query. A backup that has never been restored does not count.
- The embedding model and documents can be rebuilt; the database (conversations, feedback, chunks) is what needs the backup.

## 6. Monitoring on a budget

- Spring Boot Actuator health and Micrometer metrics; logs as JSON to stdout, rotated by Docker.
- Uptime check from outside (a free uptime monitor) on the health endpoint and the login page, alerting by e-mail.
- Disk usage and memory alerts with a small cron script, or a free hosted metrics plan if the phase 5 plan decides so (decision).

## 7. Risks and exit plan

| Risk | Mitigation |
| --- | --- |
| Oracle cuts limits or changes terms again | stay within the documented allowance; watch Oracle notices; exit plan below |
| "Out of host capacity" when creating the A1 instance | try other availability domains or later; create the instance early in phase 5 |
| Account suspended or instance reclaimed | backups outside Oracle; whole server described in the repo (`deploy/`, cloud-init); rebuild runbook tested once |
| 12 GB is not enough | measure in phase 5 load tests; first shrink heaps and Ollama, then decide on paid hosting (decision) |
| Public exposure of an internal tool | login on every page, IP allowlist until SSO, security headers, no real data without approval |

Exit plan: the same `deploy/` Compose setup runs on any arm64 or x86 VPS or a company server; moving is a DNS change plus a restore.
