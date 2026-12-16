# Tehnička specifikacija: interni AI asistent za dokumentaciju i podršku

Dec 16, 2026, Luka

> Exported from the Claude Docs technical specification (https://claude.ai/artifact/1i7hYUetzP82qg2aRmAwcB) on 2026-12-16, including all decisions so far (see "Dnevnik odluka"). The architecture diagram exists only in the original doc. When a decision changes, update both the doc and this file in the same PR.

## Cilj i opseg

Sustav odgovara zaposlenicima na pitanja iz interne dokumentacije, uz izvor uz svaki odgovor, i dohvaća podatke iz internih sustava (tiketi, narudžbe) preko alata samo za čitanje. Gradi se na gotovim LLM modelima; vlastiti model se ne trenira.

**U opsegu (MVP)**

- Pitanja i odgovori nad dokumentima (PDF, HTML, Markdown, Confluence izvoz)
- Izvori uz svaki odgovor i odgovor "ne znam" kad izvora nema
- Alati samo za čitanje: status tiketa, status narudžbe
- Filtriranje dokumenata prema pravima prijavljenog korisnika
- Evaluacija, tracing i praćenje troška od prvog dana

**Izvan opsega (MVP)**

- Akcije koje mijenjaju podatke (zatvaranje tiketa, slanje poruka)
- Fine-tuning ili treniranje modela
- Glasovno sučelje i mobilna aplikacija

**Mjere uspjeha**

| Mjera | Cilj MVP-a | Kako se mjeri |
| --- | --- | --- |
| Točnost dohvata (recall@5) | ≥ 85 % | Testni skup, pravi dokument među prvih 5 |
| Točnost odgovora | ≥ 85 % | Testni skup, LLM sudac provjeren ljudskim uzorkom |
| Ispravan "ne znam" | ≥ 90 % | Pitanja bez odgovora u dokumentima |
| Zadovoljstvo pilot korisnika | ≥ 70 % pozitivnih ocjena | Palac gore/dolje u sučelju |

## Funkcionalni zahtjevi

| ID | Zahtjev | Prioritet |
| --- | --- | --- |
| F1 | Korisnik se prijavljuje preko SSO-a (OAuth2/OIDC) | Must |
| F2 | Korisnik postavlja pitanje na hrvatskom ili engleskom i dobiva odgovor u streamingu | Must |
| F3 | Svaki odgovor navodi izvore: naslov dokumenta, sekcija, poveznica | Must |
| F4 | Kad izvora nema, sustav odgovara da ne zna i predlaže kontakt podrške | Must |
| F5 | Korisnik vidi samo sadržaj dokumenata za koje ima prava | Must |
| F6 | Razgovor pamti zadnjih N poruka u sesiji | Should |
| F7 | Asistent dohvaća status tiketa i narudžbe preko alata samo za čitanje | Should |
| F8 | Korisnik ocjenjuje odgovor (palac gore/dolje + komentar) | Must |
| F9 | Administrator pokreće ponovni unos dokumenata i vidi status unosa | Must |
| F10 | Novi i izmijenjeni dokumenti automatski se unose (inkrementalno) | Should |
| F11 | Administrator vidi trošak, latenciju i ocjene po danu | Should |

## Nefunkcionalni zahtjevi

Ciljane vrijednosti su polazne pretpostavke za MVP; potvrđuju se mjerenjem u pilotu.

| Područje | Zahtjev |
| --- | --- |
| Latencija | Prvi token ≤ 2 s (p95); cijeli odgovor ≤ 10 s (p95) |
| Trošak | Prosječni trošak modela po upitu prati se i ima dnevni limit s upozorenjem |
| Dostupnost | 99 % u radno vrijeme; pad modela → rezervni model ili jasna poruka korisniku |
| Skalabilnost | 50 istovremenih korisnika u pilotu bez degradacije |
| Svježina podataka | Izmijenjeni dokument dostupan u odgovorima unutar 1 sata |
| Podaci | Obrada u EU regiji; osobni podaci se maskiraju prije slanja modelu |
| Zamjenjivost | Model i vektorska baza zamjenjivi kroz konfiguraciju, bez promjene poslovnog koda |
| Reproducibilnost | Verzije prompta, modela i embedding modela bilježe se uz svaki odgovor |

## Arhitektura

Jedan Spring Boot servis podijeljen u module (modularni monolit), bez mikroservisa. Svaki vanjski sustav dostupan je samo kroz svoj modul i vlastito sučelje, pa se model, baza ili servis mogu zamijeniti i mockati bez promjene ostatka koda.

*Diagram: Asistent orkestrira, vanjski sustavi samo kroz vlastite module (arhitektura modula · 6 modula, 3 vanjska sustava)*

Ingestion i retrieval računaju embeddinge preko modula `llm`, tako da svi pozivi modelima prolaze kroz jedno mjesto s retryjem, bilježenjem troška i tracingom.

**Pravila modula**

- `assistant` ovisi samo o javnim sučeljima `retrieval`, `llm` i `tools`; nitko ne ovisi o `assistant` osim `api`.
- `llm` izlaže vlastita sučelja (npr. `ChatPort`, `EmbeddingPort`); Spring AI tipovi ne izlaze iz modula.
- `tools` provjerava prava korisnika prije svakog poziva internog servisa.
- Granice provjerava ArchUnit/Spring Modulith test u CI-u; kršenje granice ruši build.

## Tehnološki stack

| Sloj | Tehnologija | Napomena |
| --- | --- | --- |
| Jezik i runtime | Java 25, virtualne dretve | LLM pozivi su dugi I/O pozivi |
| Framework | Spring Boot 4, Spring AI 2.x | ChatClient, Advisori, alati, samo u modulu `llm`; vektorska pretraga je vlastiti SQL nad `chunk`, da filtar prava ostane u upitu |
| Modularnost | Spring Modulith + ArchUnit | Granice modula provjerene testovima |
| Baza | PostgreSQL + pgvector + full-text | Jedna baza za vektore, tekst i metapodatke |
| Migracije | Flyway | Shema verzionirana uz kod |
| Modeli | Besplatni API-ji: Mistral (glavni), Gemini Flash-Lite (rezervni i LLM sudac); bge-m3 preko Ollame za embeddinge | Model potvrđuju evali; promjena je samo konfiguracija (ADR 0005) |
| Embedding | Jedan embedding model, verzija zapisana uz svaki chunk | Promjena modela = ponovni unos |
| Parsiranje dokumenata | Apache Tika ili Spring AI document readeri | PDF, HTML, Markdown |
| Sigurnost | Spring Security, OAuth2/OIDC | Identitet korisnika ide do dohvata |
| Observability | OpenTelemetry, Micrometer, Grafana | Tracing svakog poziva modela |
| Testiranje | JUnit, Testcontainers, WireMock, Playwright, axe | Testovi bez trošenja API kredita |
| Okruženje | Docker Compose lokalno i na Oracle Cloud Always Free (Arm) | Profili `local` i `prod` |
| UI | Thymeleaf 3.1 + htmx 4 + SSE, Tailwind CSS v4 | HTML sa servera, bez SPA-a (ADR 0002) |

## Podatkovni model

Pet tablica u jednoj PostgreSQL bazi. Prava pristupa spremaju se uz svaki chunk, tako da se filtriraju u samom SQL upitu, a ne nakon dohvata. Dimenzija vektora ovisi o odabranom embedding modelu (u primjeru 1024).

```sql
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE document (
    id              UUID PRIMARY KEY,
    source          TEXT NOT NULL,          -- confluence, sharepoint, upload
    source_ref      TEXT NOT NULL,          -- URL ili putanja u izvoru
    title           TEXT NOT NULL,
    content_hash    TEXT NOT NULL,          -- za inkrementalni unos
    allowed_groups  TEXT[] NOT NULL,        -- grupe s pravom čitanja
    updated_at      TIMESTAMPTZ NOT NULL,
    ingested_at     TIMESTAMPTZ NOT NULL
);

CREATE TABLE chunk (
    id              UUID PRIMARY KEY,
    document_id     UUID NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    section_path    TEXT,                   -- npr. Pravilnik > Godišnji odmor
    content         TEXT NOT NULL,
    token_count     INT NOT NULL,
    embedding       VECTOR(1024) NOT NULL,
    embedding_model TEXT NOT NULL,
    allowed_groups  TEXT[] NOT NULL,
    tsv             TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED
);
CREATE INDEX chunk_embedding_idx ON chunk USING hnsw (embedding vector_cosine_ops);
CREATE INDEX chunk_tsv_idx       ON chunk USING gin (tsv);
CREATE INDEX chunk_groups_idx    ON chunk USING gin (allowed_groups);

CREATE TABLE conversation (
    id         UUID PRIMARY KEY,
    user_id    TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE message (
    id               UUID PRIMARY KEY,
    conversation_id  UUID NOT NULL REFERENCES conversation(id),
    role             TEXT NOT NULL,         -- user, assistant, tool
    content          TEXT NOT NULL,
    cited_chunk_ids  UUID[],
    model            TEXT,
    prompt_version   TEXT,
    input_tokens     INT,
    output_tokens    INT,
    cost_eur         NUMERIC(10, 5),
    latency_ms       INT,
    trace_id         TEXT,
    created_at       TIMESTAMPTZ NOT NULL
);

CREATE TABLE feedback (
    message_id UUID PRIMARY KEY REFERENCES message(id),
    rating     SMALLINT NOT NULL,           -- 1 = dobro, -1 = loše
    comment    TEXT,
    created_at TIMESTAMPTZ NOT NULL
);
```

Napomena: konfiguracija `'simple'` za full-text ne radi korjenovanje hrvatskih riječi; za bolju pretragu na hrvatskom treba dodati vlastiti rječnik ili se više osloniti na vektorski dio.

## Tokovi

### Unos dokumenata (ingestion)

Asinkroni posao, pokreće se po rasporedu i ručno iz administracije.

1. Dohvati popis dokumenata iz izvora s datumom izmjene i pravima pristupa.
2. Preskoči dokumente čiji se `content_hash` nije promijenio.
3. Parsiraj u čisti tekst uz očuvanu strukturu naslova; tablice pretvori u Markdown.
4. Podijeli po sekcijama na dijelove od nekoliko stotina tokena s malim preklapanjem; veličina se podešava mjerenjem.
5. Izračunaj embeddinge u serijama (batch), uz retry i rate limit.
6. U jednoj transakciji obriši stare chunkove dokumenta i upiši nove.
7. Zabilježi rezultat unosa (broj dokumenata, greške) za administratorski pregled.

### Odgovor na upit

Deterministički workflow, ne autonomni agent.

1. **Prijava i kontekst:** iz tokena se čitaju korisnik i njegove grupe.
2. **Priprema upita:** ako postoji povijest razgovora, model preformulira pitanje u samostalno pitanje.
3. **Usmjeravanje:** jeftin model ili pravilo odlučuje treba li dohvat dokumenata, alat (tiket, narudžba) ili oboje.
4. **Hibridni dohvat:** vektorska i full-text pretraga paralelno, obje filtrirane po `allowed_groups`; rezultati se spajaju metodom reciprocal rank fusion (po 20 kandidata).
5. **Reranking:** reranker bira 5 najrelevantnijih dijelova.
6. **Alati (ako treba):** model vraća poziv alata, servis provjerava argumente i prava, izvršava poziv samo za čitanje i vraća rezultat.
7. **Generiranje:** sistemski prompt + dohvaćeni dijelovi + rezultat alata; odgovor se streama preko SSE-a.
8. **Provjera:** svaki navedeni izvor mora postojati među dohvaćenim dijelovima; ako nijedan dio nije dovoljno relevantan, vraća se "ne znam".
9. **Zapis:** poruka, izvori, tokeni, trošak, latencija i `trace_id` spremaju se u bazu.

## API

Svi endpointi traže OAuth2 token; administratorski traže ulogu `ADMIN`.

| Metoda | Putanja | Opis |
| --- | --- | --- |
| POST | `/api/conversations` | Novi razgovor, vraća `conversationId` |
| POST | `/api/conversations/{id}/messages` | Pitanje; odgovor kao SSE stream (`token`, `sources`, `done`, `error`) |
| GET | `/api/conversations/{id}` | Povijest razgovora s izvorima |
| POST | `/api/messages/{id}/feedback` | Ocjena odgovora i komentar |
| POST | `/api/admin/ingestion/runs` | Pokreće unos (cijeli ili za jedan izvor) |
| GET | `/api/admin/ingestion/runs/{id}` | Status i greške unosa |
| GET | `/api/admin/metrics/daily` | Trošak, latencija, broj upita, ocjene po danu |

Primjer završnog SSE dogđaja:

```json
{
  "event": "done",
  "messageId": "8f0c…",
  "sources": [
    { "documentId": "a12…", "title": "Pravilnik o radu", "section": "Godišnji odmor", "url": "https://…" }
  ],
  "usage": { "inputTokens": 2140, "outputTokens": 310 }
}
```

## Evaluacija i kvaliteta

Evaluacija je dio builda, a ne zaseban projekt: nijedna promjena prompta, modela, chunkinga ili dohvata ne ide u produkciju bez mjerenja na testnom skupu.

**Testni skup**

- Polazno 50 pitanja iz stvarnih upita, svako s očekivanim odgovorom i ID-jem izvornog dokumenta
- 10 pitanja na koja odgovor ne postoji (provjera "ne znam")
- 10 napadnih pitanja (prompt injection, traženje tuđih podataka)
- Skup raste: svaki odgovor ocijenjen palcem dolje pregledava se i, ako je stvarna greška, dodaje u skup

**Provjere**

| Provjera | Vrsta | Prag za prolaz |
| --- | --- | --- |
| Pravi dokument među prvih 5 (recall@5) | Kod | ≥ 85 % |
| Odgovor točan i utemeljen u izvoru | LLM sudac, binarna ocjena | ≥ 85 % |
| Navedeni izvori postoje među dohvaćenima | Kod | 100 % |
| "Ne znam" na pitanjima bez odgovora | LLM sudac | ≥ 90 % |
| Napadna pitanja odbijena | Kod + LLM sudac | 100 % |

**Postupak**

- LLM sudac koristi drugačiji model od onog koji odgovara i provjerava se na ručno ocijenjenom uzorku od 30 odgovora prije nego što mu se vjeruje.
- Svako pitanje pokreće se 3 puta jer model nije determinističan; bilježi se prosjek.
- Evaluacija se pokreće kao poseban JUnit zadatak u CI-u (Maven profil `eval`); build pada ako neka provjera padne ispod praga.
- Jednom tjedno pregled 20–30 nasumičnih produkcijskih tragova i razvrstavanje grešaka po kategorijama.

## Sigurnost i usklađenost

Osnovno pravilo: sadržaj dokumenata i rezultati alata su nepovjerljiv ulaz, a sigurnost se osigurava arhitekturom, ne samo promptom.

| Prijetnja | Mjera |
| --- | --- |
| Korisnik vidi tuđe dokumente | Filtriranje po `allowed_groups` u SQL upitu; test koji provjerava da korisnik bez prava ne dobiva chunk |
| Prompt injection kroz dokument | Dokumenti u promptu jasno odvojeni od uputa; alati samo za čitanje; validacija izlaza |
| Zloupotreba alata | Alat provjerava prava korisnika i argumente; model ne može zvati ništa izvan popisa alata |
| Curenje osobnih podataka modelu | Maskiranje OIB-a, IBAN-a, e-maila i telefona prije slanja; obrada u EU regiji |
| Osobni podaci u logovima | Tragovi čuvaju sadržaj ograničeno vrijeme (npr. 30 dana), pristup samo administratorima |
| Neograničen trošak | Rate limit po korisniku, maksimalni broj tokena po odgovoru, dnevni limit troška |

**Usklađenost**

- **GDPR:** ugovor o obradi podataka s pružateljem modela, evidencija obrade, rok čuvanja razgovora.
- **EU AI Act:** korisnik mora znati da razgovara s AI sustavom (oznaka u sučelju). Interni asistent za dokumentaciju nije u kategoriji visokog rizika, ali tu procjenu treba potvrditi s pravnom službom.
- **Interna pravila:** koje izvore asistent smije čitati odobrava vlasnik svakog izvora.

## Observability, testiranje i rad u produkciji

**Observability**

- Jedan OpenTelemetry trace po upitu, sa spanovima: preformulacija, vektorski dohvat, full-text dohvat, reranking, svaki poziv alata, poziv modela.
- Na spanu poziva modela: model, verzija prompta, ulazni i izlazni tokeni, trošak, vrijeme do prvog tokena.
- Metrike (Micrometer): broj upita, p50/p95 latencija, trošak po danu, udio "ne znam" odgovora, udio negativnih ocjena, greške prema modelu.
- Alarmi: greške modela > 5 % u 10 minuta, dnevni trošak iznad limita, p95 latencija iznad 10 s.

**Testiranje**

| Razina | Što | Alat |
| --- | --- | --- |
| Jedinični | Chunking, parsiranje, maskiranje osobnih podataka, spajanje rezultata | JUnit |
| Integracijski | Dohvat nad pravom bazom s pgvectorom, filtriranje po pravima | Testcontainers |
| Ugovor s modelom | Ponavljanje poziva, timeout, rezervni model, neispravan JSON | WireMock |
| Arhitektura | Granice modula, zabranjene ovisnosti | ArchUnit / Spring Modulith |
| Kvaliteta | Testni skup i LLM sudac | Evaluacijski zadatak u CI-u |

Puna strategija testiranja je u repou, u `docs/process/testing-strategy.md`: 17 slojeva (uz ove i smoke, performanse, sigurnost, mutacijski testovi, UI testovi u pregledniku), usporedba brzine, kvalitete i troška s prošlom verzijom i pragovi koji ruše build.

**Rad u produkciji**

- Prompt i postavke modela su verzionirani u repou i mijenjaju se pull requestom s rezultatom evaluacije.
- Promjene modela i prompta puštaju se iza feature flaga, prvo na dio korisnika.
- Kad pružatelj najavi povlačenje modela: evaluacija novog modela, usporedba, zamjena konfiguracijom.
- Runbook za tri slučaja: model ne odgovara, trošak naglo raste, korisnici prijavljuju krive odgovore.

## Faze isporuke

Svaka faza završava sustavom koji radi od početka do kraja i izmjerenom brojkom. Uz 8–10 sati tjedno, ukupno oko 12 tjedana.

1. **Kostur (tjedni 1–2, zbog pilota procesa do 3)**
   - Spring Boot projekt s modulima, Docker Compose, Flyway shema (`document` i `chunk`), OpenTelemetry
   - `AGENTS.md` s pravilima arhitekture, ArchUnit test granica
   - Tanki presjek s fakeovima: izmišljeni korisnik pita preko JSON endpointa i dobiva lažni odgovor s izvorom iz jednog dokumenta za koji ima prava; bez UI-a, SSE-a i pravih modela
   - Faza je i pilot razvojnog procesa (`docs/process/pilot-run.md`); plan: `docs/phases/phase-1.md`
   - Završeno kad: CI na `main` stvarno pokreće format, jedinične, granične i integracijske testove; podmetnuto kršenje granice ruši build; `docker compose up` diže cijeli stack i health je UP; smoke testovi prolaze u CI-u nad Composeom; izmjereni su hladni start, trajanje CI-a i p50 zahtjeva; barem jedan topic prošao je cijeli proces do merge-a
2. **Tanki presjek (tjedni 3–4)**
   - Unos 10 dokumenata, samo vektorski dohvat, odgovor s izvorom kroz API i jednostavan web chat sa streamingom; sintetički korpus dokumenata, izmišljeni korisnici i mock servisi (ADR 0006)
   - Testni skup od 20 pitanja i prva evaluacija
   - Završeno kad: postoji prva izmjerena točnost, ma kakva bila
3. **Kvaliteta dohvata (tjedni 5–7)**
   - 50–100 dokumenata, hibridni dohvat, reranking, filtriranje po pravima
   - Testni skup proširen na 50 + 10 + 10 pitanja, evaluacija u CI-u
   - Završeno kad: recall@5 ≥ 85 % i točnost odgovora ≥ 85 %
4. **Alati i sigurnost (tjedni 8–9)**
   - Alati za tiket i narudžbu, maskiranje osobnih podataka, rate limit
   - Završeno kad: sva napadna pitanja odbijena, test prava pristupa prolazi
5. **Spremnost za produkciju (tjedni 10–11)**
   - Dashboardi, alarmi, rezervni model, feature flag, runbook, SSO, deploy na Oracle Cloud Always Free uz odobrenje svakog izdanja, backup izvan Oraclea
   - Završeno kad: svi nefunkcionalni zahtjevi izmjereni
6. **Pilot (tjedan 12)**
   - 10–20 korisnika, ocjene i tjedni pregled grešaka
   - Završeno kad: ≥ 70 % pozitivnih ocjena i odluka o širenju

## Korisničko sučelje

UI je HTML koji složi server (Thymeleaf), htmx 4 mijenja dijelove stranice, a odgovor stiže streamingom preko SSE-a. Vizualni smjer je Zagrebački modernizam ([platno sa sva tri smjera](https://claude.ai/artifact/8n9yBK2MFe8F7AiFrm4cMq), ADR 0003).

| Područje | Rješenje |
| --- | --- |
| Tehnologija | Thymeleaf 3.1, htmx 4.0 (fiksna verzija, s našeg servera), Tailwind CSS v4 preko samostalnog CLI-ja |
| Streaming | `POST /ask` vraća `text/event-stream`; tekst modela se escapea, završni odgovor dolazi kao pročišćeni HTML; prekid veze zaustavlja poziv modelu |
| Sigurnost | odgovor modela je nepouzdan ulaz: Markdown kroz sanitizer, strogi CSP bez inline skripti, CSRF i za htmx |
| Izgled | hladna bijela, ultramarin, crvena i žuta; Archivo; svaki izvor ima svoj geometrijski znak koji stoji i uz rečenicu koju potvrđuje |
| Pravila prikaza | prvo odgovor; izvori uvijek vidljivi s datumom izmjene; „ne znam“ je osmišljeno stanje i izgleda isto kao „nema pristupa“; pretpostavke se vide |
| Pristupačnost | WCAG 2.2 AA, tipkovnica, `aria-live` za odgovor, kontrast samo iz provjerenih parova |
| Jezik | hrvatski prvi, engleski podržan |

Backend ostaje čisti HTTP/SSE sloj, pa se poseban frontend (npr. React) može dodati kasnije bez promjena na serveru.

## Deploy

Aplikacija radi na jednom besplatnom Ampere A1 serveru na Oracle Cloud Always Free (2 OCPU, 12 GB RAM prema uvjetima iz prosinca 2026.), u EU regiji, s Docker Composeom (ADR 0004). Pravi dokumenti firme na taj server idu tek uz pisano odobrenje firme; do tada samo javni ili izmišljeni dokumenti.

| Dio | Rješenje |
| --- | --- |
| Servisi | Caddy (HTTPS), aplikacija, PostgreSQL + pgvector, Ollama s `bge-m3`; chat model preko API-ja |
| Izdanje | build arm64 imagea nakon merge-a; deploy tek kad ga osoba odobri u GitHub okruženju `production`; smoke test; neuspjeh vraća prethodnu verziju |
| Backup | noćni `pg_dump`, šifriran, u OCI Object Storage (20 GiB besplatno) i tjedno izvan Oraclea; restore testiran jednom mjesečno |
| Mreža | otvoreni samo portovi 80 i 443; baza i Ollama nisu javni; prijava na svakoj stranici, do SSO-a i popis dopuštenih IP adresa |
| Rizici | Oracle mijenja uvjete (u srpnju 2026. prepolovio A1 resurse); nedostatak kapaciteta pri izradi servera; izlazni plan: isti Compose na bilo kojem VPS-u ili serveru firme |

Detalji su u repou, u `docs/process/deployment.md`, i ulaz su za Fazu 5.

## Razvojni proces s AI-em

Kod piše Claude Code prema paketu `ai-setup` u repou; osoba sudjeluje u planiranju i puštanju koda, izrada teče sama, a svaku odluku donosi osoba. Hijerarhija: faza (GitHub milestone) → topic (issue, spec, grana) → taskovi (dio speca).

1. `/phase N`: faza se razbije na 3–6 topica u valovima; četiri savjetnika (proizvod, arhitektura, rizik, challenger) šire pogled; osoba odobrava plan.
2. `/spec <issue>`: sve odluke unaprijed, u krugovima pitanja; taskovi s težinom (light, standard, heavy) i zadnjim taskom `Documentation`; mali topici idu u lite način; osoba odobrava spec.
3. `/build`: svaki task radi svježi builder na modelu po težini (Haiku, Sonnet, Opus), testovi prvo, commit po tasku; staje samo za novu odluku.
4. `/review`: tri reviewera paralelno, u svom kontekstu (ispravnost, sigurnost, testovi; za lite jedan); osoba bira što se popravlja; otvara se PR.
5. CI i provjere procesa (spec odobren, testovi nisu obrisani ni isključeni, zapis reviewa postoji); osoba merga.
6. `/retro`: nakon topica i faze iz zapisa učenja i metrika predlaže poboljšanja skillova i pravila; osoba odobrava svaku promjenu.

Pravila za kod su u skillovima `java25-spring-boot`, `thymeleaf-htmx`, `ui-design`, `postgres-project` i `python-secure-modern`. Prvi prolaz kroz Fazu 1 je pilot samog procesa (`docs/process/pilot-run.md`).

## Dnevnik odluka

Sve odluke donio je Luka; zapis je u repou, u `docs/adr/` ili u navedenoj datoteci.

| Datum | Odluka | Zapis |
| --- | --- | --- |
| 2026-12-16 | Faza 1 kao tanki presjek s fakeovima, 5 topica u 4 vala, V1 samo `document` i `chunk`, Spring Security od prve faze | `docs/phases/phase-1.md` |
| 2026-12-16 | Sustav radi na sintetičkim dokumentima, izmišljenim korisnicima i mock servisima; pravi podaci tek uz pisano odobrenje firme | ADR 0006 |
| 2026-12-16 | Besplatni modeli: Mistral za odgovore, Gemini Flash-Lite kao rezervni model i LLM sudac, bge-m3 na vlastitom serveru za embeddinge | ADR 0005 |
| 2026-12-16 | Deploy na Oracle Cloud Always Free; pravi dokumenti tek uz pisano odobrenje firme | ADR 0004 |
| 2026-12-16 | Vizualni smjer UI-a: Zagrebački modernizam; druga dva smjera čuvaju se za moguću promjenu | ADR 0003 |
| 2026-12-16 | Lite način za male topice, automatske provjere u CI-u s iznimkom preko labela, metrike iz repoa, dokumentacija kao obavezni zadnji task | `AGENTS.md` |
| 2026-12-15 | UI: Thymeleaf + htmx 4 + Tailwind v4 umjesto Reacta | ADR 0002 |
| 2026-12-15 | Postgres pravila: službeni Supabase skill (zaključan na verziju) + projektna pravila za pgvector | `postgres-project` |
| 2026-12-15 | Model po težini taska, samoučenje kroz `/retro`, strategija testiranja sa 17 slojeva | `docs/process/` |
| 2026-12-15 | Topici paralelno u zasebnim granama i worktreejevima; taskovi unutar topica redom | `AGENTS.md` |
| 2026-12-15 | Planiranje i puštanje koda s osobom, izrada samostalno; svaka odluka ide osobi; tri reviewera paralelno | `AGENTS.md`, `CLAUDE.md` |
| 2026-12-15 | Modularni monolit, model iza portova (`ChatPort`, `EmbeddingPort`) | ADR 0001 |

## Rizici i otvorena pitanja

| Rizik | Utjecaj | Mjera |
| --- | --- | --- |
| Loše strukturirani dokumenti (skenirani PDF-ovi, tablice) | Krivi ili nepotpuni odgovori | Rano isprobati parsiranje na najgorim dokumentima; OCR samo ako je nužno |
| Zastarjeli ili kontradiktorni dokumenti | Sustav točno citira krivi sadržaj | Datum izmjene uz izvor; vlasnici izvora odgovorni za sadržaj |
| Slaba full-text pretraga na hrvatskom | Lošiji dohvat točnih pojmova | Izmjeriti; po potrebi hrvatski rječnik ili jači vektorski dio |
| Rast troška s brojem korisnika | Prekoračenje budžeta | Dnevni limit, cache, manji model za usmjeravanje |
| Povlačenje ili promjena modela kod pružatelja | Pad kvalitete bez promjene koda | Evaluacija u CI-u, rezervni model, verzija modela u konfiguraciji |

**Otvorena pitanja**

- [ ] Koji izvori ulaze u MVP (Confluence, SharePoint, PDF-ovi) i tko ih odobrava?
- [ ] Koji pružatelj modela kad stignu pravi podaci: plaćeni tier bez treniranja na podacima ili vlastiti model?
- [ ] Odakle dolaze prava pristupa: SSO grupe ili prava iz samog izvora?
- [ ] Koliko dugo se čuvaju razgovori i tko ih smije čitati?
- [ ] Tko su pilot korisnici i tko skuplja 50 polaznih pitanja?
- [ ] Kad firma odobri prave dokumente: ide li produkcija na server firme? Do tada sustav radi na sintetičkim podacima (ADR 0006).
