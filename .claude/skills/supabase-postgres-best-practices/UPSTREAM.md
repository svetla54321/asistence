# Upstream

- Source: https://github.com/supabase/agent-skills/tree/main/skills/supabase-postgres-best-practices
- Commit: c9be0e931b7930f7d02126d04774d904c381e7d7 (2026-10-02)
- Skill version: 1.6.0 (per CHANGELOG)
- License: MIT (copied as LICENSE)
- Vendored: 2026-12-15. Every file was read before it was added; no prompt-injection, network or credential instructions were found.

Rules for this copy:
- Do not edit these files. Project-specific rules and corrections live in the `postgres-project` skill, which overrides this one.
- Supabase-only parts do not apply here: `auth.uid()`, the `authenticated` / `anon` / `service_role` roles, Supabase pooler ports (5432 / 6543).
- Updating: a person reviews the upstream diff, replaces the folder in one commit, and updates the commit hash above. Never auto-update.
