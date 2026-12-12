# AGENTS.md

## What this repo is

MiraCsX: a CloudStream 4 extension repo — 23 Android-library modules, one per Indonesian streaming site. Each module compiles to a `.cs3` plugin consumed by the CloudStream app. It is not an app; there is no single runnable target.

Branches:
- `main` — source only. Never commit `.cs3`, `plugins.json`, or CI artifacts here.
- `builds` — artifacts (`.cs3`, `plugins.json`, `repo.json`), written **only by CI** (`.github/workflows/build.yml`). Never push or force-push to it manually; never edit its files from a feature branch.

## Layout

- Every top-level dir containing `build.gradle.kts` is auto-included as a Gradle module — `settings.gradle.kts` scans for it. **Do not edit settings.gradle.kts for new plugins** (the "add to settings.gradle.kts" step in README.md is stale).
- A plugin module = `build.gradle.kts` (has `version` + a `cloudstream { description, tvTypes, iconUrl, ... }` block) + `src/main/kotlin/com/indo/<Site>.kt` (provider, extends `MainAPI`/`Plugin`) + `<Site>Plugin.kt`.
- Shared deps (NiceHttp, jsoup, jackson 2.13.1, khttp, coroutines, rhino) are declared once in root `build.gradle.kts` for all subprojects.

## Build commands

On this machine the local env must be sourced first, or Gradle fails with "JAVA_HOME is not set":

```bash
source /home/lrdnet/tools/env.sh    # JDK 17 (~/tools/jdk-17.0.21.1+2) + ANDROID_HOME (~/tools/android-sdk)
```

- Compile one module: `./gradlew :Idlix:assembleDebug` (~30s–3min; good enough for verification)
- Build `.cs3` for all modules (what CI does): `./gradlew make makePluginsJson`
- CI excludes unstable modules by reading `unstable-modules.list` in `.github/workflows/build.yml` (currently: `GfyMultimedx Indomax21`), skipping `:<m>:make :<m>:writeCacheEntry`. Keep `unstable-modules.list` in sync with the ⚠️/🧪 status in README.md. When a module stabilizes, remove it there. `modules.txt` is the full module name list for reference.
- After any local build, clean generated dirs: `rm -rf */build .gradle` (they're gitignored, but keep the tree clean).

## Conventions

- Toolchain: AGP 8.7.3, Kotlin 2.3.0, Gradle 8.12, compile/target SDK 35, min SDK 21, JVM 17.
- The CloudStream Gradle plugin is **pinned to commit `32895aedb6366f5075d9e5bca3ef8902ee45f06b`** of recloudstream/gradle (root `build.gradle.kts`). Do not switch it to a branch name, tag, or -SNAPSHOT.
- Bump the module's `version` in its `build.gradle.kts` when you change its behavior.
- Conventional Commits (`feat(Idlix): …`, `fix(Sflix): …`, `chore:`, `docs:`). User preference: batch today's related work into **one commit** before pushing, and push `main` directly.
- Keep `changelog.md` in sync with functional changes; a separate `docs:` commit for it is fine.

## Site debugging

- Plugins scrape live sites; most breakage is site-side (domain rotation, new player/extractors). Several sites rotate domains (e.g. Idlix mirrors z2/z3, `idlix.com`/`idlixian.com` 301 to the current one). Update `mainUrl` and keep mirror/failover logic when that happens.
- Verify with `curl` + a browser `User-Agent` and `Referer` headers; many sites (Idlix, Sflix, etc.) expose JSON APIs you can inspect without a browser.
- When a browser is needed (JS-rendered player, Turnstile): Playwright is at `~/node_modules` — run with `NODE_PATH=/home/lrdnet/node_modules xvfb-run -a node script.js` under `/tmp/opencode`. Cloudflare blocks naive headless; use headed Chromium under Xvfb.
- Scope fixes to the affected module only; other modules must stay untouched.

## Gotchas

- CI `build.yml` has `paths-ignore: ['*.md']` — markdown-only pushes do **not** trigger a build. Use `workflow_dispatch` to rebuild manually.
- The CI manifest intentionally strips `fileHash` from the published `plugins.json` (CloudStream caches it and new builds change the hash → "Mismatched digest"). Don't "fix" that.
- Credentials: workflow auth is `${{ secrets.PAT_TOKEN || github.token }}`. Never commit tokens/keys; the repo is public.
- No test suite exists. Verification = `./gradlew :<Module>:assembleDebug` (or `:assembleRelease`) + manual API checks against the live site.
