# Security: rules, unsafe → safe pairs, review checklist

Treat as untrusted: HTTP input (body, query, headers, cookies, file uploads), files, environment
from users, message queues, third-party APIs, database content written by users, and **LLM output
and retrieved documents**.

## Injection

### SQL

```python
# UNSAFE
cur.execute(f"SELECT * FROM users WHERE email = '{email}'")
session.execute(text(f"SELECT * FROM users WHERE email = '{email}'"))

# SAFE: DB-API placeholders (psycopg uses %s, sqlite3 uses ?)
cur.execute("SELECT id, email FROM users WHERE email = %s", (email,))

# SAFE: SQLAlchemy
stmt = select(User).where(User.email == email)
session.execute(text("SELECT id FROM users WHERE email = :email"), {"email": email})
```

Identifiers (table/column names, `ORDER BY` fields) can't be parameters: map user choices through an
allow-list.

```python
SORTABLE = {"created": User.created_at, "name": User.name}
column = SORTABLE.get(sort_key)
if column is None:
    raise ValidationFailedError("invalid sort key")
stmt = select(User).order_by(column)
```

### Shell / subprocess

```python
# UNSAFE
os.system(f"convert {filename} out.png")
subprocess.run(f"convert {filename} out.png", shell=True)

# SAFE
subprocess.run(
    ["convert", "--", str(path), str(out_path)],
    check=True, timeout=60, capture_output=True,
)
```

- Argument list, `shell=False` (default), `check=True`, `timeout=`.
- `--` before user-supplied paths so they can't be read as options.
- Use absolute paths for executables in privileged contexts (`shutil.which` once at startup).

### HTML / templates

- Jinja2 with `autoescape=select_autoescape()` (or always on); never `Markup()` on user input.
- Never build HTML with f-strings; t-strings only with a function that escapes interpolations.

### Other sinks

LDAP, XPath, regex built from input (`re.escape` it), log injection (strip CR/LF or use structured
logging), header injection (reject CR/LF in header values), format strings (`str.format` with
user-controlled templates can read attributes: never let users supply the template).

## Code execution and deserialization

```python
# UNSAFE on untrusted data
eval(expr); exec(code); pickle.loads(blob); marshal.loads(blob)
yaml.load(text, Loader=yaml.Loader); shelve.open(user_path)
jsonpickle.decode(text); torch.load(f)          # torch.load: use weights_only=True

# SAFE
json.loads(text)                                 # then validate with Pydantic
yaml.safe_load(text)
ast.literal_eval(small_literal)                  # literals only; cap input size first
```

- XML from outside: `defusedxml.ElementTree.fromstring(...)` (blocks XXE, billion laughs).
- Pickle is only acceptable for data your own process wrote and nobody else can modify; sign it
  with HMAC if it crosses a trust boundary, or better, use JSON/msgpack.

## Files, paths, archives

```python
from pathlib import Path

BASE = Path("/srv/uploads").resolve()

def safe_path(user_name: str) -> Path:
    candidate = (BASE / user_name).resolve()
    if not candidate.is_relative_to(BASE):
        raise PermissionDeniedError("path escapes upload directory")
    return candidate
```

- Generate stored file names yourself (UUID); keep the user's name only as metadata.
- Validate upload size, extension allow-list, and content type (sniff magic bytes, don't trust
  `Content-Type`).
- `tarfile`: `tar.extractall(dest, filter="data")` (rejects absolute paths, `..`, devices, unsafe
  links). `zipfile`: check every member's resolved path is inside `dest`, and cap total size and
  file count (zip bombs).
- Temp files: `tempfile.NamedTemporaryFile`, `TemporaryDirectory`, `mkstemp`. Never `mktemp`.
- Permissions: create sensitive files with `os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)`.

## Secrets and configuration

```python
from pydantic import SecretStr, PostgresDsn
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="APP_", env_file=".env", extra="forbid")

    database_url: PostgresDsn
    api_key: SecretStr
    debug: bool = False


settings = Settings()                     # load once at startup, pass it down
client = make_client(settings.api_key.get_secret_value())
```

- Never commit `.env`; commit `.env.example` without values.
- `SecretStr` keeps secrets out of `repr`, logs, and tracebacks; call `get_secret_value()` only at
  the point of use.
- Rotate keys; scope them to least privilege; separate keys per environment.
- Scan the repo for secrets in CI (gitleaks, trufflehog, or GitHub secret scanning).

## Randomness, hashing, crypto

| Need | Use | Never |
|---|---|---|
| Tokens, reset links, API keys | `secrets.token_urlsafe(32)` | `random`, `uuid1` |
| Compare secrets | `hmac.compare_digest(a, b)` | `==` |
| Password storage | `argon2-cffi` (`PasswordHasher`) or `bcrypt` | SHA-*, MD5, unsalted anything |
| Message auth | `hmac.new(key, msg, "sha256")` | `sha256(key + msg)` |
| Encryption | `cryptography` (`Fernet` or AES-GCM via `AESGCM`) | hand-written, ECB, `pycrypto` |
| Integrity checksum | `hashlib.sha256` / `blake2b` | MD5/SHA1 for anything security-relevant |
| JWT | `PyJWT` with explicit `algorithms=["RS256"]`, audience, issuer, expiry checks | `algorithms` omitted, `alg: none`, `verify_signature=False` |

TLS: never `verify=False`. For private CAs, pass the CA bundle path.

## Network and SSRF

- Timeouts on every request (`httpx.Timeout(10.0, connect=3.0)`); size limits on responses you read.
- When fetching user-supplied URLs: allow-list schemes (`https`) and hosts; resolve DNS and reject
  private, loopback, link-local, and metadata addresses (`ipaddress.ip_address(x).is_private`,
  `.is_loopback`, `.is_link_local`, `169.254.169.254`); disable or re-check redirects.
- Don't forward user-controlled headers to internal services.

## Web application

- Authentication at the edge (OAuth2/OIDC, sessions with `Secure`, `HttpOnly`, `SameSite` cookies).
- **Authorization per object** in the service layer: "can this user access order 42?", not only
  "is this user logged in?". Most real breaches are broken object-level authorization.
- Return 404 (not 403) for objects the user may not know exist.
- CORS: explicit origin allow-list; never `*` with credentials.
- CSRF protection for cookie-authenticated, state-changing endpoints.
- Rate limiting and request body size limits; pagination caps.
- Security headers (CSP, HSTS, X-Content-Type-Options, frame-ancestors) at the proxy or middleware.
- No debug mode, auto-reload, interactive docs with secrets, or stack traces in production responses.
- Validate redirects (`next=` params) against an allow-list.

## Logging and privacy

- Never log secrets, tokens, passwords, full card numbers, or full personal data; redact at the
  logging layer (a filter/processor), not by remembering at every call site.
- Structured logs; strip CR/LF from user values in plain-text logs.
- Keep personal data retention short and documented (GDPR).

## Dependencies and supply chain

- Lockfile committed (`uv.lock`); install with `uv sync --locked` (fails if the lock is stale).
- `pip-audit` (or an equivalent vulnerability scanner) in CI; Dependabot or Renovate for updates.
- Review new dependencies: maintainer activity, download counts, typosquatting (`reqeusts`), what
  they execute at install time.
- Pin GitHub Actions to commit SHAs; least-privilege `permissions:` in workflows.
- Publish with trusted publishing (OIDC), not long-lived PyPI tokens.
- Container images: slim base, non-root user, no build tools in the runtime stage, scanned.

## LLM and RAG code paths

- Model output is untrusted input: validate JSON with Pydantic (`Model.model_validate_json`), cap
  lengths, and never pass it to `eval`, shell, SQL, file paths, or URLs without the same checks as
  user input.
- Retrieved documents can contain prompt injection; keep them clearly separated from instructions,
  and give tools least privilege (read-only by default, permission checks inside the tool).
- Never put secrets in prompts; mask personal data before sending to external models where required.
- Log prompts and responses only with redaction and a retention limit.

## Static analysis

- Ruff rules `S` (flake8-bandit) on, plus `B`, `DTZ`, `TRY`, `ASYNC`. Treat `S` findings as
  review items: fix, or suppress with `# noqa: S603  # reason`.
- Optional deeper scans: Bandit, Semgrep (`p/python`), CodeQL in CI.

## Security review checklist

1. Every input enters through a validated model with size/length limits.
2. No string-built SQL, shell, HTML, or paths; allow-lists for identifiers.
3. No `eval`/`exec`/`pickle`/`yaml.load`/unsafe XML on external data.
4. Subprocess: list args, no shell, timeout.
5. File access: containment check, safe archive extraction, generated names.
6. Secrets: settings + `SecretStr`, none in code/logs/errors; `secrets` for tokens.
7. Crypto: library primitives, argon2/bcrypt for passwords, TLS verify on, JWT algorithms pinned.
8. AuthZ per object on every read and write; 404 for hidden objects.
9. Timeouts and limits on every network call; SSRF guards on user URLs.
10. Dependencies locked, scanned, reviewed; Actions pinned; images non-root.
11. LLM output and retrieved text treated as untrusted.
