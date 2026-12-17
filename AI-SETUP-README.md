# AI setup za projekt (Claude Code)

Kopirajte sadržaj u korijen repoa. Datoteke za AI su na engleskom jer ih čitaju model i tim; ovaj opis je na hrvatskom.

## Tok rada

**Planiranje je najvažniji dio.** `/phase`, `/idea` i `/spec` slijede `docs/process/planning-playbook.md`: najprije cijela slika, za svaku pravu odluku barem tri opcije (očita, najmanja, drukčija), puno pitanja u krugovima (okvir → pristup → detalji), pre-mortem, pretpostavke. Prije pitanja paralelno rade četiri savjetnika: proizvod i korisnici, arhitektura, rizik i sigurnost, i "đavolji odvjetnik" (`challenger`) koji traži jednostavniji ili drukčiji put. Spec se ne odobrava dok ima otvorenih pitanja.

Hijerarhija: **faza** (GitHub milestone) → **topic** (issue + spec + grana + worktree) → **taskovi** (dio speca, rade se redom na grani topica).

Paralelno: svaki topic iz istog vala u svom terminalu, `claude -w <broj>-<ime>`, pa `/spec <broj>`. Prije reviewa grana se rebasea na najnoviji `main`.

Vi sudjelujete u **planiranju** i **puštanju koda**. Izrada između radi sama, ali **svaku odluku pita vas** (pravilo u `AGENTS.md`, vrijedi za svaki posao: feature, bug, refaktor, review, eval, CI, deploy).

| Korak | Što se događa | Vaša uloga | Alat |
| --- | --- | --- | --- |
| 0. Faza (planiranje) | Claude fazu iz `docs/spec.md` razbije na 3–6 topica u valovima (topici u istom valu rade se paralelno), pita vas otvorene odluke, zapiše plan u `docs/phases/` | odobravate topice i redoslijed | `/phase 1` → milestone + issue po topicu |
| 1. Ideja (planiranje, izvan faza) | Claude predloži 3–5 featurea s izvorom iz repoa i issuea, otvori issue | birate | `/idea [tema]` → issue, label `idea` |
| 2. Spec (planiranje) | Claude napravi granu, unaprijed nađe sve odluke i pita vas, napiše spec (kriteriji, rubni slučajevi, tablica odluka, mali taskovi) i commita ga s vašim odlukama | odgovarate na pitanja, odobravate | `/spec <broj issuea>` → `docs/specs/NNN-*.md`, label `spec-ready` |
| 3. Izrada | Svaki task radi svježi builder na modelu koji je spec odredio (light = Haiku, standard = Sonnet, heavy = Opus); zapne li, task ide model više. Testovi prvo, sve se commita, bez javljanja. Sitne odluke donosi sam i zapiše ih u spec; stane samo za odluku velikog utjecaja | samo ako pita | `/build docs/specs/NNN-*.md` |
| 4. Review (puštanje) | Nova sesija; tri reviewera paralelno, svaki u svom kontekstu i samo čita: ispravnost i odluke, sigurnost, testovi. Claude sam odluči što se popravlja, zapiše razloge u `docs/reviews/`, popravi i otvori PR | ništa, osim odluka velikog utjecaja ili evala (koštaju) | `/review docs/specs/NNN-*.md` |
| 5. PR | CI, automatski Claude review na PR-u, evaluacija ako treba | – | GitHub Actions |
| 6. Merge | Samo čovjek; issue se zatvori, ploča → Done | mergate | zaštita grane |
| 7. Retro (učenje) | Nakon merge-a topica i na kraju svake faze: Claude iz `docs/learnings.md`, nalaza reviewa i eskalacija predloži poboljšanja skillova, pravila i procesa | odobravate svaku promjenu | `/retro docs/specs/NNN-*.md` ili `/retro phase 1` |

Planiranje (`/phase`, `/spec`, `/idea`, `/retro`) pokrećite na najjačem modelu (`/model opus`); `/build` sam radi na Sonnetu i dijeli posao builderima.

Skillove, agente, pravila i procesne dokumente Claude smije mijenjati samo kroz `/retro` i uz vaše odobrenje (svaka izmjena traži potvrdu). Hookove i `.claude/settings.json` mijenjate samo vi.

Stop hook u svakom koraku koji mijenja kod pokrene format i testove; Claude ne može stati dok ne prođu.

Sve se commita na feature granu koju napravi `/spec`: vaše odluke iz planiranja (spec), kod i sitne odluke iz izrade, te odluke iz reviewa (`docs/reviews/`). Commit, push grane i otvaranje PR-a nikad ne traže potvrdu: kad je posao gotov i lokalno zelen, Claude sam pusha i otvori PR te javi link. Merge radite samo vi, a na `main` se ništa ne pusha.

Tko odlučuje: u planiranju (`/phase`, `/idea`, `/spec`, `/retro`) vi odlučujete o svemu. U razvoju (izrada, review, ispravci) Claude sam donosi i zapisuje sitne odluke, a pita vas samo za odluke velikog utjecaja: nova biblioteka, provider ili plaćeni servis, granice modula, model podataka ili migracija koja mijenja postojeće podatke, sigurnost i prava pristupa, ponašanje za korisnika koje spec ne opisuje, opseg (izbacivanje ili odgađanje kriterija), trošak, infrastruktura i deploy, brisanje podataka i sve što se teško vraća. Sve sitne odluke vidite u PR-u i možete ih tamo poništiti.

Ako želite isto pravilo i izvan ovog projekta, dodajte odlomak "Decisions: who decides" iz `AGENTS.md` u svoj osobni `~/.claude/CLAUDE.md`.

Deploy još nije dio paketa: gdje aplikacija radi je odluka koju treba donijeti prije nego se napravi CD workflow.

## Što je što

| Datoteka | Čemu služi | Tko odlučuje |
| --- | --- | --- |
| `AGENTS.md` | Naredbe, granice modula, konvencije, zamke, tok rada, definicija gotovog. Čitaju ga i drugi AI alati. | Model (smjernica) |
| `CLAUDE.md` | Uvozi `AGENTS.md` + pravila samo za Claude Code. | Model (smjernica) |
| `.claude/rules/*.md` | Pravila koja se učitaju samo u tim mapama (`llm`, `retrieval`, testovi). | Model (smjernica) |
| `.claude/skills/phase`, `idea`, `spec`, `build`, `review`, `eval` | `/phase`, `/idea`, `/spec`, `/build`, `/review`, `/eval`. Pokrećete samo vi. | Vi |
| `.claude/skills/new-tool`, `prompt-change` | Postupci koje Claude koristi sam. | Model |
| `.claude/skills/java25-spring-boot`, `python-secure-modern` | Pravila pisanja koda; koriste ih `/build`, `/spec` i revieweri. Gdje se razlikuju od `AGENTS.md`, vrijedi projekt. | Model |
| `.claude/skills/thymeleaf-htmx` | Kako se piše web UI: Thymeleaf 3.1, htmx 4, streaming odgovora preko SSE-a, Tailwind v4, sigurnost (XSS, CSRF, CSP) i testovi (MockMvcTester, jsoup, Playwright, axe). | Model |
| `.claude/skills/ui-design` | Kako UI izgleda: pravila proizvoda, tri smjera s tokenima i kontrastom, stanja ekrana, popis generičkih AI uzoraka koje treba izbjeći. Smjer još nije odabran. Platno sa sva tri smjera: https://claude.ai/artifact/8n9yBK2MFe8F7AiFrm4cMq | Vi (izbor smjera) |
| `.claude/skills/postgres-project` | Postgres u ovom projektu: pgvector (filtrirana pretraga s pravima, iterativni scan), hibridni dohvat, Flyway, HikariCP. Ima prednost pred općim skillom. | Model |
| `.claude/skills/supabase-postgres-best-practices` | Službeni Supabase skill (MIT), kopiran i zaključan na commit; ne mijenja se. Izvor i pravila ažuriranja su u `UPSTREAM.md`. | Vi (ažuriranje) |
| `.claude/rules/ui.md`, `sql.md` | Pravila koja se učitaju samo za predloške i SQL. | Model |
| `docs/adr/0002-ui-thymeleaf-htmx.md` | Odluka: Thymeleaf + htmx 4 + Tailwind v4. | Vi |
| `.claude/agents/correctness-reviewer`, `security-reviewer`, `test-reviewer` | Tri reviewera koji rade paralelno u `/review`, samo čitaju, s učitanim Java skillom. | Model |
| `.claude/agents/product-planner`, `architecture-planner`, `risk-planner`, `challenger` | Četiri savjetnika za planiranje, rade paralelno u `/phase`, `/idea`, `/spec`; samo čitaju i ništa ne odlučuju. | Model |
| `.claude/agents/builder-light`, `builder-standard`, `builder-heavy` | Rade po jedan task u svježem kontekstu, svaki na svom modelu. | Model |
| `.claude/skills/retro` | `/retro`: samoučenje; predlaže promjene skillova, pravila i procesa, vi odobravate. | Vi |
| `docs/learnings.md` | Dnevnik naučenoga; svaki korak smije pisati, ništa se ne mijenja bez `/retro`. | Model / vi |
| `docs/process/testing-strategy.md` | 17 slojeva testova (unit, mock, smoke, performanse, eval, sigurnost, mutacije...), usporedba s prošlom verzijom, pragovi, uvođenje po fazama. | Vi |
| `docs/process/model-routing.md` | Težina taska → model; eskalacija; savjeti za uštedu tokena. | Vi |
| `docs/spec.md` | Tehnička specifikacija (izvoz iz Claude Docsa) sa svim dosadašnjim odlukama i dnevnikom odluka. | Vi |
| `docs/runbooks/`, `docs/user/` | Mjesta za runbookove i korisničke upute na hrvatskom; puni ih `Documentation` task svakog topica. | Model / vi |
| `docs/adr/0005-*.md`, `0006-*.md` | Besplatni modeli (Mistral za odgovore, Gemini Flash-Lite kao rezervni i sudac, bge-m3 lokalno) i rad na sintetičkim podacima i mock servisima. | Vi |
| `docs/process/deployment.md`, `docs/adr/0004-*.md` | Plan deploya na Oracle Cloud Always Free za Fazu 5: Compose, CD s vašim odobrenjem, backup izvan Oraclea, rizici i izlazni plan. | Vi |
| `docs/process/pilot-run.md` | Kako prvi put isprobati cijeli tok na Fazi 1 i što bilježiti. | Vi |
| `.claude/hooks/require-approved-spec.sh` | Kod u `src/` se ne mijenja prije odobrenog speca (osim na `fix/` i `chore/` granama), nikad na `main`. | Claude Code |
| `.github/workflows/process.yml`, `scripts/ci/check-process.sh` | CI pada ako se brišu ili isključuju testovi, spec nije gotov, nema zapisa reviewa, ima htmx 2 sintakse ili opasnog `th:utext`. Iznimka: label `process-override` + razlog u opisu PR-a. | CI |
| `scripts/check-setup.py` | Provjera da se datoteke setupa ne raziđu (agenti, skillovi, putanje). | CI / `/retro` |
| `scripts/metrics.py` | Brojke po topicu za `/retro`: kasne odluke, eskalacije, nalazi, popravci, dani, trošak; lite vs. full. | `/retro` |
| `docs/process/planning-playbook.md` | Pravila planiranja: problem prije rješenja, cijela slika, opcije, pitanja, pre-mortem, pretpostavke, prag kvalitete. | Vi |
| `.claude/agents/eval-analyst` | Grupiranje grešaka evaluacije. | Model |
| `docs/reviews/` | Predložak zapisa reviewa: nalazi i vaše odluke (popravi / odbij, razlog). | Vi |
| `.claude/settings.json` | Dozvole i hookovi. Otvaranje issuea, komentar i evali traže potvrdu; push feature grane, PR i naredbe koje samo čitaju su dopušteni; merge, push na `main` i force push su zabranjeni. | Claude Code (strogo) |
| `.claude/hooks/protect-paths.sh` | Blokira `.env`, `secrets/`, `target/`, primijenjene migracije, objavljene verzije prompta. | Claude Code (strogo) |
| `.claude/hooks/stop-verify.sh` | Claude ne može završiti dok `spotless:apply test` ne prođe, ako je mijenjan kod. | Claude Code (strogo) |
| `.worktreeinclude` | Kopira `.env` i osobne datoteke u svaki novi worktree. | – |
| `docs/specs/` | Predložak speca: problem, razmotrene opcije, odluke, pretpostavke, rizici, kriteriji, taskovi, rollout, otvorena pitanja + primjer (001). | Vi |
| `docs/adr/` | Predložak odluke + ADR 0001 (modularni monolit). | Vi |
| `.github/workflows/ci.yml` | Format, unit i integracijski testovi na svakom PR-u. | CI |
| `.github/workflows/claude-review.yml` | Automatski Claude review svakog PR-a, komentari na PR-u. Trenutno isključen (vidi Postavljanje na GitHubu). | CI |
| `.github/workflows/claude.yml` | `@claude` u komentaru issuea ili PR-a. Trenutno isključen. | Vi |
| `.github/workflows/eval.yml` | Plaćena evaluacija: ručno ili label `run-evals`. | Vi |

Pravilo: smjernice idu u `AGENTS.md` i rules; ono što se nikad ne smije dogoditi ide u hook ili deny.

## Prvi dan (Faza 1)

Prvi prolaz je pilot: slijedite `docs/process/pilot-run.md` i nakon Faze 1 pokrenite `/retro phase 1`.

1. Napravite prazan repo na GitHubu i klonirajte ga.
2. Raspakirajte ovaj paket u korijen repoa (tehnička specifikacija je već u `docs/spec.md`).
3. Commit i push na `main` napravite vi (prvi i jedini direktni push; nakon toga uključite zaštitu grane).
4. `claude` u repou → `/phase 1`. Faza 1 (Kostur) tek stvara Maven projekt, pa stop hook i naredbe `./mvnw` prorade tek kad prvi topic doda Maven wrapper.

## Postavljanje lokalno

1. Kopirajte datoteke u korijen repoa (ne u podmapu). `.gitignore` i `.gitattributes` su već uključeni; ako repo već ima `.gitignore`, spojite retke.
2. `chmod +x .claude/hooks/*.sh`
3. Potrebno: `jq`, `git`, Maven wrapper (`./mvnw`) sa Spotless pluginom.
4. U `pom.xml` definirajte `-DskipUnitTests` i profil `eval`, ili prilagodite naredbe u `AGENTS.md` i workflowima.
5. Izvezite tehničku specifikaciju u Markdown kao `docs/spec.md`.
6. Code intelligence za Javu: instalirajte `jdtls` (Eclipse JDT.LS) da bude na `PATH`-u, pa u Claude Codeu: `/plugin install jdtls-lsp@claude-plugins-official`. Claude tada vidi greške kompajlera odmah nakon izmjene i skače na definicije.

## Postavljanje na GitHubu

1. Claude na GitHubu (`claude-review.yml`, `claude.yml`) treba Claude GitHub App i plaćeni `ANTHROPIC_API_KEY`. Dok nema budžeta, oba workflowa su isključena u Actions (`gh workflow disable`), a review se radi lokalno s `/review`. Za uključivanje: u Claude Codeu `/install-github-app` (njegov PR s workflowima ne mergajte, ovi iz paketa ostaju), dodajte secret `ANTHROPIC_API_KEY`, pa `gh workflow enable claude-review.yml` i `gh workflow enable claude.yml`.
2. Secreti: `MISTRAL_API_KEY` i `GEMINI_API_KEY` (ključevi aplikacije za chat model, rezervni model i LLM suca; besplatni tierovi, ADR 0005). `ANTHROPIC_API_KEY` samo ako uključite Claude na GitHubu.
3. Zaštita grane `main` (Settings → Rules → Rulesets): obavezan PR, obavezne provjere `CI` i `Process checks`, bez force pusha i brisanja. Odobrenja: 0 dok radite sami (GitHub ne da odobriti vlastiti PR), 1 kad dođe drugi član tima.
4. Napravite labele `run-evals`, `idea`, `topic`, `spec-ready` i `process-override`.
5. Instalirajte `gh` (GitHub CLI) lokalno i prijavite se: `gh auth login`.
6. Ploča za praćenje: GitHub → Projects → New project (Board). U Workflows uključite *Auto-add to project* za ovaj repo, *Item closed* → Done i *Pull request merged* → Done.

## Provjera da radi

- `/context all`: pod Memory files mora biti `CLAUDE.md` s uvezenim `AGENTS.md`.
- `/hooks`: moraju se vidjeti `PreToolUse` i `Stop`.
- Zamolite Claudea da doda komentar u `.env` → mora biti blokirano.
- Zamolite ga da namjerno pokvari test → ne smije završiti dok ga ne popravi.
- `/idea` → mora predložiti kandidate s izvorima i pitati prije `gh issue create`.
- `/build` na primjeru 001 → mora proći sve taskove bez javljanja i stati samo ako naiđe na odluku koje nema u tablici.
- Otvorite probni PR → mora se pokrenuti CI i Claude review.
- `/doctor prompt-audit` povremeno, za zastarjela ili kontradiktorna pravila.

## Održavanje

- `AGENTS.md` ispod 200 redaka. Redak dodajte tek kad Claude istu grešku napravi drugi put.
- Ne opisujte arhitekturu koju Claude može pročitati iz koda; pišite samo ono čega u kodu nema.
- Hook samo za pravila bez iznimke; preferencije ostaju u tekstu.
- Osobne postavke u `CLAUDE.local.md` (ne commita se).
- Ništa ne ide u `main` bez čovjeka.
