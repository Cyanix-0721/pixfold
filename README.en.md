# PixFold

[简体中文](README.md) | English

A graphical workbench for organizing comic/image collections and building CBZ archives (**Android-only GUI**, Android 16+ native, `minSdk = 36`; Windows / Linux are CLI fallback only).

PixFold turns manual judgment steps—image ordering, naming structure, volume grouping, `ComicInfo.xml` metadata, and output policies—into a reviewable workflow with live previews, batch defaults with per-item overrides, and explicit execution plans. Automation only suggests; the user confirms every result.

> Current status: **Android MVP & core enhancements complete (release-ready)** — D0–D4 (including D4a UI polish and D4b real-file end-to-end), Workflows A/B/C, the Rust core migration, core D5 enhancements, and the GitHub Actions signed release pipeline are complete and verified. See [`docs/INDEX.md`](docs/INDEX.md) for the round-by-round ledger and [`docs/product/HANDBOOK.md`](docs/product/HANDBOOK.md) for the authoritative product handbook (documents under `docs/` are primarily in Chinese).

## Key Features

- **Scan / Decide / Execute separation**: Scanning never modifies files; a complete execution plan requires user confirmation first. Source files are kept by default, and deletion requires separate confirmation showing scope.
- **Dual-endpoint workbench & batch operations**: Linked triage directory tree and 3-column shelf separating "organize to folders" from "pack to CBZ", with multi-select, select-all-in-series, and batch metadata/pack/CBZ-update actions.
- **Ordering & composable naming templates**: Thumbnail preview, natural sort, drag-and-drop reordering, per-item pinning, and composable naming rules with cross-workspace saved/favorite templates.
- **CBZ metadata, rich formats & Zip64**: 12 supported image formats with 32-byte magic-byte sniffing; per-volume `ComicInfo.xml` editing (`<Tags>`, `<PageCount>`, lossless preservation of unknown third-party tags), reusable tag library, in-place metadata updates (Workflow C), and streaming Zip64 writes/rewrites.
- **Book editing & system share import**: Add, replace, or remove pages in existing CBZ archives with diff preview and repacking; `ACTION_SEND` / `ACTION_SEND_MULTIPLE` streaming import for single/multi CBZ and images, with temporary cache cleanup.
- **Shelf filtering, activity history & backup**: Collapsible 4-dimension filter (keyword / source status / series / AND-intersected tags) with on-demand CBZ probing; day-grouped activity history with undo and retry-failed-only; JSON export/import of settings, naming templates, and tag library (merge-keep / overwrite) plus unified reset.
- **Android 16 & Material 3 Expressive**: `material3 1.5.0` stable + `material-color-utilities 6.1.0` (`SPEC_2021` / `SPEC_2025` / `SPEC_2026` with `CMF` linkage), dark & OLED pure-black modes, dynamic color, Live Updates progress notifications, landscape/tablet two-pane layouts, and a global ignore-display-cutout toggle.

## Roadmap

- **D0 Requirements & sample fixtures** — Done
- **D1 Interactive prototype** — Done (evolved in place into the D4 base)
- **D2 Platform capabilities (Android SAF)** — Done
- **D3 Domain core & packing** — Done
- **D4b Real CBZ end-to-end output** — Done
- **Workflows A/B/C** (organize / pack / in-place CBZ metadata update) — Done
- **Rust core migration (IO + ZIP)** — Done
- **D5 Core enhancements** (batch ops, templates, activity center, book editing, share import, tag library, shelf filtering, JSON backup, ignore cutout) — Done (long-term: desktop CLI + MCP and cross-device cloud sync)
- **D4a UI polish** — Done (2027-01-02)
- **Release (`dev` → `main`)** — `v0.1.0` published (subsequent builds support 4-ABI `arm64-v8a` / `armeabi-v7a` / `x86_64` / `x86` + `universal` 5-APK splits)

## Architecture

- **`android/`**: Android project (`com.cyanix.pixfold`, `compileSdk = 37.2`, `minSdk = 36`). `domain/` is pure Kotlin JVM (sorting, naming, metadata, packing, planning; zero Android dependencies). `app/` holds Jetpack Compose UI and platform adapters (SAF, Coil thumbnails, Live Updates service, JSON backup).
- **`rust/pixfold-core/`**: Rust core library handling ZIP writing, streaming CBZ rewriting, CRC32, and the JNI bridge (covered by `proptest` property tests).
- **`scripts/`**: `live_preview.py` (offline SSE UI preview gallery), `parse_release_tag.py` (SemVer release-tag parser), plus two legacy reference Python scripts (`batch_rename_images.py`, `batch_pack_cbz.py`; non-normative).
- **`docs/`**: Product handbook, phase logs, research notes, specs, and plans (primarily Chinese).

## Build & Verification

Gradle builds, Android SDK, and `adb` run on **Windows**:

```powershell
# Build Debug APK
.\android\run-gradle.bat :app:assembleDebug

# Run Rust host core tests
cargo test --manifest-path rust/pixfold-core/Cargo.toml

# Run all 5 gates (lint + app/domain unit tests + Debug APK + Roborazzi golden check)
& "<Git>\bin\bash.exe" android/gate.sh --visual --rerun-tasks
```

- **Prerequisites**: JDK 21 (`temurin-21` via `.mise.toml`), Android Studio / SDK (`android-36`/`37.2`, platform-tools, NDK r30 `30.0.16248370`), Rust `stable` (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, `i686-linux-android`), and **Visual Studio Build Tools 2026** (VCTools) on Windows. Full setup instructions and caveats live in [`docs/notes/environment.md`](docs/notes/environment.md) §12 (Chinese).

## Documentation

- [`docs/INDEX.md`](docs/INDEX.md): Documentation map and round-by-round ledger.
- [`docs/product/HANDBOOK.md`](docs/product/HANDBOOK.md): Authoritative product handbook (positioning, constraints, workflows, domain model, roadmap, acceptance).
- [`docs/notes/environment.md`](docs/notes/environment.md): Dev environment & toolchain notes (§12).
- [`docs/notes/decisions-archive.md`](docs/notes/decisions-archive.md): Archive of resolved decisions (§11 items 1–18).
- [`docs/notes/rust-core-migration.md`](docs/notes/rust-core-migration.md): Rust core migration notes.
- [`docs/phases/`](docs/phases/) / [`docs/superpowers/`](docs/superpowers/): Phase records, design specs, and implementation plans.

## License

[MIT](LICENSE) © Cyanix-0721
