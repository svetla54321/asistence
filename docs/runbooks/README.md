# Runbooks

One file per operational topic: what it is, how to check it is healthy, what alerts mean, how to recover. Written for the person on call at 2 a.m., so commands are copy-pasteable and every step says what "good" looks like.

Planned (filled by the topics that build these parts):
- `deploy.md` – release, rollback, rebuild the server (phase 5, see `docs/process/deployment.md`)
- `backup-restore.md` – nightly backup, monthly restore test, full restore
- `retrieval.md` – tuning top-k, `ef_search` and chunking with evals
- `model-provider.md` – provider outage, fallback model, API key rotation, cost alert
