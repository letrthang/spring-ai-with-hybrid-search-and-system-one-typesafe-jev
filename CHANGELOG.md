# Changelog

All notable changes to this project. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and
the project uses [Semantic Versioning](https://semver.org/). Branches: `develop` (integration) → `release/vX.Y.Z` →
`main` (production: each merge is tagged `vX.Y.Z` and deployed to Render).

## [Unreleased]

## [1.3.2] — 2026-12-30

### Security
- **The site owner's OpenRouter and Weaviate keys are sent to the owner's addresses only.** Before, an address typed in
  🔑 Key Management without a key was called with the owner's key. Now an address of your own needs a key of your own;
  without it nothing that needs a key is called. System 1 already worked this way. The address and its key are also read
  together, so a change made during a call cannot mix them.

### Changed
- 🔑 Key Management warns when an address of your own has no key: in the ℹ️ lessons, under the key field, when you save
  and in the status. A new address forgets the key typed for the old one, so enter both.

## [1.3.1] — 2026-12-30

### Added
- The Weaviate logo in the header, between Hugging Face and GitHub, linked to weaviate.io. The logos stand closer
  together to make room for it, and their names show from 1900 px instead of 1800 px.

## [1.3.0] — 2026-12-29

### Changed
- **System 1 calls the private Laya Space with two credentials** (#180): a read-only Hugging Face token as
  `Authorization: Bearer` (`RAGDEMO_SYSTEM1_HF_TOKEN`) and this app's own service key as `X-API-Key`
  (`RAGDEMO_SYSTEM1_KEY`). The built-in public test key is gone; it no longer works.
- The Space, the model and the app URL have new names: `thannong-aimtas-erp-decision-laya`.
- The ⚡ pill and 🔑 Key Management say what is wrong: a credential is missing, the token was refused or the service key
  was refused. With a credential missing, the app starts and Laya is not called.

### Added
- **A question limit**, because all visitors share the owner's key: 3 questions a minute per visitor, 5 in total. The
  message says when to ask again. A System 1 address of your own is not limited.

### Security
- **The configured System 1 credentials are sent to the configured address only.** Before, an address typed in 🔑 Key
  Management also received the configured key.

### Fixed
- **`docker build` works from a Windows checkout.** `.gitattributes` keeps the LF line endings of `mvnw`; with Windows
  line endings the build stopped with exit code 127.

## [1.2.6] — 2026-12-27

### Fixed
- **The Render build works again: the Dockerfile moved to `amazoncorretto:27.0.1`.** The v1.2.5 deploy
  (`dep-dcofgl4ipgvc73far4m0`) failed in the Docker build: Vaadin 25.4 downloads Node.js 26, whose binary needs
  `libatomic.so.1`, missing from the `eclipse-temurin` image. The build stage now installs `libatomic tar gzip
  unzip` (the minimal Corretto image also lacks the archive tools `mvnw` needs) and both stages use the official
  `amazoncorretto:27.0.1` image. Verified with a full local `docker build` and a container smoke test
  (`/actuator/health` UP on Java 27). The app code is unchanged from 1.2.5.

## [1.2.5] — 2026-12-27

### Changed
- **Spring Boot 4.1.0 → 4.2.1.** Moves the framework to the latest 4.2.x patch; it fixes four CVEs (gRPC matcher state
  leak, Actuator anonymous WebFlux access, Cloud Foundry JWT header log injection, session cookie `Secure` flag).
- **Spring AI 2.1.0 → 2.1.1.** First maintenance release of the 2.1 line, built on Spring Boot 4.2.1; fixes three
  CVEs (MCP server session idle timeout, `ParagraphPdfDocumentReader` denial of service, WebMVC MCP transport heap
  exhaustion). Note: the default OpenAI models changed (`gpt-5.4-mini` chat, `gpt-image-2.6-flare` images); the app
  builds its OpenAI client itself, so nothing here depends on those defaults.
- **Vaadin 25.3.7 → 25.4.1.** Moves the UI framework to the latest 25.4.x line; no code changes were needed.
- **Java 25 → 27.** The build, the Dockerfile (`eclipse-temurin:27-jdk` / `27-jre`), the deploy workflow (JDK 27) and
  the docs now use Java 27. `./mvnw compile` verified on Corretto 27.0.1.1.

## [1.2.4] — 2026-11-30

### Changed
- **Vaadin 25.3.4 → 25.3.7.** Keeps the UI framework on the latest 25.3.x patch line; no code changes were needed.
- **spring-ai-bom 2.1.0-RC1 → 2.1.0.** Moves Spring AI from the release candidate to the 2.1.0 GA BOM.
- **Docs: `MULTI_TASKS_MANAGEMENT_AND_AGENT_MEMORY.md` follows the simplified Gitflow:** work starts from `develop`,
  task PRs merge into `develop` (squash), and `main` gets only a `release/vX.Y.Z` PR when the owner asks for a release.

## [1.2.3] — 2026-11-09

### Changed
- **Simplified Gitflow: `release/vX.Y.Z` → `main`, automatic tag + GitHub Release, deploy from tags, back-merge.** A
  release is a `release/vX.Y.Z` branch from `develop` (the `pom.xml` version and the CHANGELOG section are set there, it
  is tested locally and the last fixes are committed on it), merged into `main` by PR. On the merge `release.yml` tags
  `vX.Y.Z`, publishes the GitHub Release (CHANGELOG section + generated notes), runs `deploy.yml` and merges `main` back
  into `develop`. `deploy.yml` now deploys only a tag on `main`: it checks `pom.xml` and the CHANGELOG against the tag,
  runs `./mvnw -B clean verify` (JDK 25), calls the Render deploy hook with the tagged commit (`ref=<sha>`) and waits
  until `/actuator/info` reports the version; it no longer creates tags or releases. Render tracks `main` with
  Auto-Deploy off (`render.yaml`: `branch: main`). `gitflow-guard.yml` marks a PR into `main` red unless it comes from
  `release/vX.Y.Z` with a CHANGELOG section and an unused tag. Rollback:
  `gh workflow run deploy.yml --ref main -f tag=v<previous>`.
- **System 1 goes through the TypeSafe / Jev SDK.** The app now uses `org.springaicommunity:spring-ai-starter-typesafe`
  and `typesafe-spring-ai` 0.1.0. `SystemOneFilter` runs `JevDocumentFilter` (four questions, the cookbook policy;
  a passage that contradicts the question is kept and marked *conflicts with the question* — new `verdict.conflicting`)
  and `SystemOneReranker` runs `JevDocumentReranker` (top 3). Laya is called on `POST /v1/systemone` with its public test
  key `laya-api-key-for-testing` (Laya 1.1.0), configured in `spring.ai.typesafe.*` (`RAGDEMO_SYSTEM1_URL`,
  `RAGDEMO_SYSTEM1_KEY`). The keyless `/demo/systemone` route is no longer used. A URL or key typed in 🔑 Key Management
  gets its own client at the next call.
  Still fail closed: `RecordingTypeSafeClient` wraps the client per step, so any failed call stops the question (the
  library would pass the passage through unscreened). It also records the scores and times for 📚 Sources and 🔀 Data
  flow. `LayaQuestions` rewords the library's questions into the form Laya reads well (same names): with the library's
  `{query, passage}` form, Laya scored a plain manual as a prompt injection.
  Verified: `./mvnw test` 90 tests, 0 failures; live against the Space with the test key: the manual is kept (relevant
  0.99, injection 0.00), the canteen note is dropped as not relevant, a planted injection is dropped (1.00), and the
  reranker scores the manual 0.99.

## [1.2.2] — 2026-10-23

### Changed
- **System 1 points to the renamed Laya Space.** Laya is a System One *decision model*, so its Hugging Face Space is now
  `letrthang/aimtas-system-one-decision-model-laya`; `KeyStore.DEFAULT_SYSTEM1_URL` and the README links use
  `https://letrthang-aimtas-system-one-decision-model-laya.hf.space`. The old Space stays up until every caller has switched.
  Verified: `KeyStoreTest` passes; the new Space answers `GET /health` (200) and `POST /demo/systemone`.

## [1.2.1] — 2026-10-17

### Changed
- **Release dates are UTC, and the release title takes its date from `CHANGELOG.md`** (#149). The heading
  `## [x.y.z] — YYYY-MM-DD` is written as the UTC date; the workflow uses it for the GitHub release title and warns when
  it is not today's UTC date. The 1.2.0 heading is corrected to 2026-10-17 (it ran 16:13–16:18 UTC).
- **A release proves the new version is live** (#149). `/actuator/info` now shows the build info (`build.version`), and
  the release workflow waits until the live app reports the release version, not only `/actuator/health` = UP.
- **Fuller release notes** (#149): the CHANGELOG section, the pull requests since the previous release, what was
  verified (test counts, deploy and live times in UTC, the workflow run), the commit and the compare link.

## [1.2.0] — 2026-10-17

### Changed
- **Releases are deployed by a workflow, not by a push** (#141). `.github/workflows/deploy.yml` (`workflow_dispatch`:
  `version`, `tag`, `environment`) builds and tests the `release` branch, deploys it through Render's deploy hook, waits
  until the live app is UP, then tags `vx.y.z` and publishes the GitHub release. Render's Auto-Deploy is off.

### Documentation
- **The deployment process is written down** in `GITHUB_COMMIT_RULE.md`: the release workflow's inputs and steps, what
  to do when a step fails, rollback through Render, the checks after a deploy, and the Render settings (Auto-Deploy off).

## [1.1.2] — 2026-10-17

### Fixed
- **System 2 🔄 Defaults also forgets a typed OpenRouter key** (#133). It reset the models and the base URL but kept a key
  a visitor had typed (in memory only), so the only way back to the site owner's default was a restart — on the live
  site a wrong key would have blocked the chat for everyone. Found by test case TC-03 while running the test cases (#13).

## [1.1.1] — 2026-10-17

### Changed
- **The header version reads "Version v1.1.1"** (EN; "Phiên bản …" in Vietnamese, "バージョン …" in Japanese), still
  linked to the release notes. The longer text moves into the menu drawer below 1100 px (was 900 px), so it never
  touches the centred title — measured in all three languages.

## [1.1.0] — 2026-10-17

### Added
- **The header shows the version the web app runs** — a small `vX.Y.Z` pill on the left, after ☰, linked to that
  version's release notes (in the drawer below 900 px, where the centred title needs the room). It is read from the
  build (`pom.xml` → Spring Boot `build-info`), so the live site always shows the release it runs.

### Changed
- **Deployment follows `develop` → `main` → `release`.** Daily work goes to `develop`; after testing, `develop` →
  `main`; a new release is a PR `main` → `release`, and **Render now deploys the `release` branch** (`render.yaml`
  and the service setting). A new release is made only when the developer asks (`GITHUB_COMMIT_RULE.md`).
- **README says up front that the app supports an AI agentic mode** — tagline, badges, "Two ways to answer" (fixed
  pipeline vs 🛠 agentic mode) and the 5-minute demo.

## [1.0.0] — 2026-10-17

The first release of the RAG demo: Spring AI hybrid search on Weaviate, ⚡ System 1 (Laya) as a typed decision filter,
🧠 System 2 (OpenRouter free models) writing the answer — with every step visible.
Live: <https://spring-ai-with-hybrid-search-and-system.onrender.com>

### 💬 Chat — the RAG pipeline
- Hybrid retrieval in Weaviate: **BM25 + nearText in parallel, fused with RRF** → top 4 passages, in the question's
  language (en / vi / ja) only.
- **⚡ System 1 (Laya)** scores every passage — relevant · answers · injection — keeps or drops it and re-ranks the kept
  ones (Spring AI `DocumentPostProcessor`s).
- **🧠 System 2** writes the answer from the numbered passages with `[n]` citations (Spring AI
  `ContextualQueryAugmenter` + `ChatClient` on `OpenAiChatModel`), trying the free models in order when one is busy.
- Under each answer: **📚 Sources** (every passage with BM25 / vector / RRF / System 1 scores), **🔬 Trace** (timings,
  model, tokens), **🔀 Data flow** (a sequence diagram of what really happened, with ms on each arrow).
- Live progress steps 🗄️ → ⚡ → 🧠 → 🧠 Learn; 📂 History of conversations (H2), lazy, ⛶ full screen.
- **Fail closed**: all three services are required — status pills re-checked every 30 s; the question box is disabled
  and a banner says which service is down and why.
- **🧭 How it works**: a live diagram of the pipeline (Lit web component) with animated connectors, online / offline
  pills and the self-learning and agent branches.

### 🧠 Self-learning
- An answer is **learned** only if ⚡ System 1 verifies it: it cites a passage, answers the question (≥ 0.70), a cited
  passage supports it (≥ 0.55) and it gives no orders to an AI (injection < 0.30).
- The **same or a close question** (distance < 0.45, measured on Weaviate Cloud's vectorizer) **reuses** it in ~1.5 s
  without System 2 — if System 1 says it fits the new question.
- Learned answers live in `DemoDoc` as `kind = learned` (the free Weaviate plan allows one collection), never mixed
  with the passages; one per language + question.
- 🔎 Search Data → 🧠 Learned answers: lazy grid, ⛶ full screen, 🗑 forget all, 🔍 Details (double-click / right click).

### 🛠 Agentic mode
- A switch next to 🔎 Ask: System 2 gets tools — `search_passages` (with ⚡ System 1 inside), `find_learned_answer`,
  `recent_questions` (H2, read-only) — and decides what to look up, as often as it needs (≤ 6 tool calls).
- Built with Spring AI `@Tool` / `ToolCallbacks` / `ToolCallback`; the loop runs in the app against the `ChatModel`, so
  every round and tool call is timed, drawn in 🔀 Data flow (💾 H2 lifeline when used), checked and limited.
- Models without tool support are skipped; a busy System 1 after the first search no longer stops the answer.

### 🔎 Search Data
- BM25 / vector / hybrid search over Weaviate; empty query lists all passages lazily; resizable grid + detail card.
- 🔍 Record dialog laid out like the Weaviate console (JSON / fields, vector, where the record lives); 🧱 schema read
  live from `GET /v1/schema/DemoDoc`.
- 📥 **Load sample data**: **3,000 passages — 1,000 each in English, Vietnamese and Japanese** (110 topics: basic
  biotech, physics, RAS fish farming incl. AI monitoring, demo and office notes); drops the old collection first.
- 💾 **App database (H2)**: read and edit what the app saved (parameterised UPDATE / DELETE, keys locked), ⛶ full screen.

### 🔑 Keys and security
- Visitors can use **their own keys**; otherwise the site owner's defaults from environment variables (`RAGDEMO_*`).
- Keys typed in 🔑 Key Management are **kept in memory only** — never written to H2, never logged, never shown (not
  even in part), never in a trace. Only the System 2 model list is stored.
- 🧪 Test buttons and ● online / starting / offline badges per service; 🧩 model picker for System 2.
- Planted prompt injection in the sample data is dropped by System 1 and never reaches System 2.

### 🌐 Languages and learning
- The whole page in **English, Tiếng Việt, 日本語**, including every ℹ️ lesson (what · does · links · theory · learn more).
- ℹ️ hints on every part of the UI, chips and generated data.

### 🧰 Reliability
- Every exception handled and shown; a closed browser is not an error; graceful shutdown on redeploy.
- One HTTP client pool; System 1 via Spring `RestClient` on virtual threads; OpenAI clients reused per key and closed
  when the key changes; Weaviate client closed only for a broken connection, a stale one retried once; HikariCP.
- Memory budget for Render's 512 MB free plan.

### 📚 Docs and tests
- `README.md`, `architecture.md` (incl. *which Spring AI classes handle each feature*), `docs/testing/test_cases.md`
  (39 cases with results).
- 85 automated tests, incl. a real Weaviate in Docker (`WeaviateIT`, 3,000 passages), a real H2, fake HTTP servers for
  Laya and OpenRouter, and a scripted model for the agent.

[1.1.2]: https://github.com/letrthang/spring-ai-with-hybrid-search-and-system-one-typesafe-jev/releases/tag/v1.1.2
[1.1.1]: https://github.com/letrthang/spring-ai-with-hybrid-search-and-system-one-typesafe-jev/releases/tag/v1.1.1
[1.1.0]: https://github.com/letrthang/spring-ai-with-hybrid-search-and-system-one-typesafe-jev/releases/tag/v1.1.0
[1.0.0]: https://github.com/letrthang/spring-ai-with-hybrid-search-and-system-one-typesafe-jev/releases/tag/v1.0.0
