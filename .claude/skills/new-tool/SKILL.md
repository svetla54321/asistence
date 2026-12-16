---
name: new-tool
description: Add a new tool the assistant model can call (e.g. look up ticket or order status). Use whenever a task adds or changes an assistant tool.
arguments: tool
---
Add the assistant tool `$tool`.

1. Read `docs/spec.md` (Security section) and an existing tool in `tools/internal/` as the pattern.
2. Tools are read-only unless the spec says otherwise. If this one changes data, stop and ask: it needs a human-confirmation step first.
3. Write the tool description for the model as carefully as a prompt: what it does, when NOT to use it, each parameter with an example, and how it differs from similar tools.
4. Validate arguments and check the caller's permissions before calling the internal service. Return a short, structured result; errors as a clear message the model can act on.
5. Tests: unit test for argument validation and permission denial; WireMock test for the internal service (timeout, 404, 500).
6. Add at least 3 eval cases to `src/test/resources/eval/tools/` (normal use, should-not-use, permission denied).
7. Finish with `./mvnw -q test` output as evidence.
