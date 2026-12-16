# Tailwind CSS v4 in a Maven project

## Contents
1. Build with the standalone CLI
2. Entry file and design tokens
3. Class conventions with Thymeleaf
4. Fonts
5. Dev loop

Sources: Tailwind CSS v4 documentation (installation with the CLI, `@theme`, `@source`, detecting classes in source files) and the standalone CLI release notes.

## 1. Build with the standalone CLI

- Pin the version (`4.3.x`) in `pom.xml` as a property and record the SHA-256 of each platform binary you use (Linux x64 for CI, macOS/Windows for developers).
- A script `scripts/tailwind.sh` downloads `tailwindcss-<platform>` for the pinned version from the GitHub release into `target/tools/` if missing, verifies the checksum, and makes it executable.
- Maven: `exec-maven-plugin` in `generate-resources` runs
  `target/tools/tailwindcss -i src/main/css/app.css -o target/classes/static/css/app.css --minify`.
- The generated CSS is not committed. CI caches `target/tools/`.
- Alternative that some teams prefer: a dedicated Maven plugin that wraps the standalone CLI. Use it only if it is maintained and pins the same version; record the choice in an ADR.

## 2. Entry file and design tokens

```css
/* src/main/css/app.css */
@import "tailwindcss";

/* Thymeleaf templates are not in the default scan paths. */
@source "../resources/templates";
@source "../resources/static/js";

@theme {
  /* Values come from the project design skill. Names are roles, not hues. */
  --color-surface: #F4F5F2;
  --color-ink: #13204A;
  --color-primary: #1B3FA0;
  --color-accent: #C8322B;
  --color-signal: #E8B415;
  --color-muted: #3B4A73;

  --font-sans: "Archivo", system-ui, sans-serif;

  --radius-control: 0px;
}

@layer components {
  .source-card { @apply flex gap-4 border-2 border-ink bg-white p-4 text-ink no-underline; }
  .skip-link { @apply sr-only focus:not-sr-only focus:absolute focus:p-3 focus:bg-signal; }
}
```

The palette above is an example: the design skill owns the real tokens, and only role names (`surface`, `ink`, `primary`, `accent`) are used in templates.

## 3. Class conventions with Thymeleaf

- Tailwind finds classes by scanning files for complete strings. Write classes whole:
  - good: `th:classappend="${selected} ? 'bg-primary text-white' : 'bg-surface'"`
  - bad: `th:class="|bg-${color}-600|"` (Tailwind never sees `bg-red-600`)
- Repeated groups of utilities become a component class in `@layer components` or a Thymeleaf fragment, not copy-paste.
- No `style=""` from templates (CSP forbids inline styles); dynamic values become a small set of classes.
- Arbitrary values (`w-[371px]`) only for one-off layout fixes, never for colours or fonts.

## 4. Fonts

- Self-host `woff2` files under `static/fonts/` with `@font-face` in `app.css` and `font-display: swap`.
- Include the Latin Extended subset: Croatian needs č, ć, đ, š, ž.
- Do not load fonts from Google's servers in users' browsers (CSP and privacy); download the files once and check the licence (most Google Fonts are OFL).

## 5. Dev loop

- `tailwindcss ... --watch` in one terminal, `./mvnw spring-boot:run` with DevTools in another; Thymeleaf cache is off with DevTools.
- Spring Boot serves `target/classes/static`, so the watched output appears on reload.
