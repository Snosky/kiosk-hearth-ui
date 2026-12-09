# AGENTS.md — Hearth UI (Kiosk Satellite Design System)

This document defines the architecture, visual identity, internationalization, and engineering rules for **Hearth UI**, an open-source, multilingual Design System plugin for **Kiosk Satellite** native dashboards.

---

## 1. Project Mission & Scope

- **Goal**: Provide a cohesive, public, community-ready Kiosk Satellite plugin offering reusable **native dashboard cards**, **skins (themes)**, **voice skins**, **overlays**, and **UI utilities** to enhance Kiosk Satellite / Kiosk Assistant.
- **Public & Generic**: Never hardcode personal names, private Home Assistant entity IDs, household-specific scripts, or private URLs. Every card and feature must work out-of-the-box for any user via standard Home Assistant domains and configurable card/plugin settings.
- **Multilingual (i18n)**: All user-facing strings (card labels, settings titles/descriptions, date/time formats, empty states, error messages) must be externalized into localization resources (starting with English `en` and French `fr`, structured for easy community contributions). Never hardcode single-language strings in templates or Kotlin/Java code.
- **Accessible & Ergonomic**:
  - Minimum touch target size: `≥ 44dp`.
  - High contrast in both Light and Dark modes.
  - Configurable typography scaling (`font_scale`) where appropriate.
  - Responsive across diverse kiosk form factors (compact 5" screens like Echo Show 5, 8"–10" tablets like Echo Show 8 and Lenovo Tab M10, and wall-mounted displays).
- **100% Offline-First**: Never load external CDNs for fonts, icons, or assets. Bundle all fonts, icons, and templates inside the plugin package.

---

## 2. Visual Identity (Inherited from `HomeAssitantAI`)

Hearth UI carries forward the **Warm Bento / Warm Glass & Warm Matte** visual identity established in `HomeAssitantAI`:

- **Aesthetic Direction**: Modern, clean, tactile, and warm (inspired by Apple Home & soft Bento grids) — subtly tinted matte/glass surfaces, crisp `1px` rims, soft gradients, and balanced spacing.
- **Typography**: **Plus Jakarta Sans** (bundled locally in `assets/fonts/`).
- **Geometry & Material Tokens**:
  - Card corner radius: `18` (`squircle: true`)
  - Control roundness: `0.42`, `maxRadius: 14`, `rimWidth: 1`
  - **Warm Glass**: Subtle linear gradient surface + radial top-left highlight + `blur.sigma: 12` on capable devices.
  - **Warm Matte Fallback**: Automatic clean matte rendering without blur on constrained devices (e.g., Echo Show 5) for smooth performance.
- **Core Palette Family** (each supporting automatic Light & Dark modes):
  1. **Walnut & Honey** (`walnut-honey` / *Noyer & Miel*):
     - Light: Oat linen `#f4f0e8`, accent `#a86d28`
     - Dark: Matte walnut `#0d0b0a`, surface `#171411`, accent `#dca255`
  2. **Nocturnal Plum** (`nocturnal-plum` / *Prune Nocturne*):
     - Light: Soft plum `#f5f2f4`, accent `#7f4e71`
     - Dark: Nocturnal plum `#130f12`, accent `#cb90b9`
  3. **Bronze & Espresso** (`bronze-espresso` / *Bronze & Expresso*):
     - Light: Ivory parchment `#f6f2ec`, accent `#9a6338`
     - Dark: Espresso `#12100e`, accent `#d49b6a`
  4. **Warm Stone** (`warm-stone` / *Pierre Chaude*):
     - Light: Soft limestone `#f3f2ee`, accent `#527268`
     - Dark: Warm slate `#101212`, accent `#89b5a6`

---

## 3. Technical Architecture (Kiosk Satellite Plugin)

- **Official Documentation**: [Kiosk Satellite Docs](https://github.com/jxlarrea/kiosk-satellite/tree/main/docs) — in particular:
  - [`native-dashboards.md`](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/native-dashboards.md) (native dashboard cards, layout, theming, actions)
  - [`plugins.md`](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/plugins.md) (plugin manifest, SDK, capabilities, packaging)
- **Manifest**: `kiosk-satellite-plugin.json` (`schemaVersion: 1`, `apiVersion: 1`, `id: "hearth-ui"`).
- **Capabilities**: `dashboard.skin`, `dashboard.card`, `overlay`, `entities`, `host.read`, `ha`, `voice.skin`, `voice.text`.
- **Directory Structure (Target)**:
  - `assets/skins/` — Skin JSON definitions (`walnut-honey.json`, `nocturnal-plum.json`, `bronze-espresso.json`, `warm-stone.json`).
  - `assets/cards/` — Declarative native card templates.
  - `assets/fonts/` — Bundled `PlusJakartaSans.ttf` and related weights.
  - `assets/i18n/` — Localization files (`en.json`, `fr.json`, etc.).
  - `src/` — Plugin source code (Kotlin/Java entry class, card handlers, voice skin renderer, overlays, event engine).
  - `tools/` — Build, manifest validation, and test scripts (`build.py`, `test.py`, `validate_plugin.py`).
  - `tests/` — Unit and plugin validation tests.
  - `docs/` — Architecture, skinning guide, card reference, and contribution guidelines.

---

## 4. Engineering & Quality Rules

- **No Secrets**: Never commit API keys, Home Assistant tokens, private IPs, or personal identifiers.
- **Consistent Naming Prefix**: Every card (`dashboard.cards[].name`) and skin/theme (`dashboard.skins[].name`) must be prefixed with `"Hearth UI - "` (e.g., `"Hearth UI - Thermostat"`, `"Hearth UI - Walnut & Honey"`) so users can easily locate them in Kiosk Satellite's card and theme pickers.
- **Native Compatibility & Independent Card Configuration**:
  - Every card must respect Kiosk Satellite's native settings and configuration types (Appearance, Tap/Hold Actions, Visibility, Grid Sizing, and standard setting field types such as `entity`, `text`, `switch`, `select`, `number`, `icon`) whenever applicable.
  - Each card instance must be **independently configurable** in its own card settings (`cards[].settings`), **not** via global plugin settings. For example, if a Music Assistant media player card includes a button to display a QR code or URL, that URL/QR configuration must be a setting on the card itself so multiple card instances can each use their own URL/entities. Reserve global plugin settings strictly for plugin-wide features (e.g., global overlays, voice skin, fleet/device profiles, or shared event themes).
- **Clean Code**: Keep functions small, modular, and well-documented. Avoid duplicating card styling or state-mapping logic across templates — centralize shared tokens and helpers.
- **Keep Up to Date with Kiosk Satellite**: Regularly check Kiosk Satellite releases and [official documentation](https://github.com/jxlarrea/kiosk-satellite/tree/main/docs) to see if new native features can enhance existing cards or if any plugin features/workarounds have become deprecated or redundant.
- **Verification**: Always run local tests (`python3 tools/test.py` / `npm test`) and validate the plugin manifest, skin schemas, card templates, and localization keys before committing or pushing (also enforced via the `.husky/pre-commit` hook). Report only observed test/build results.
- **Atomic & Revertible Commits**: Commit changes in small, logical, self-contained units (one feature, card, skin, or fix per commit) with clear messages (e.g., Conventional Commits) so any modification can be cleanly rolled back via `git revert` without impacting unrelated work. Avoid bundling unrelated changes into a single commit.
- **Versioning, Tagging & Releases**: Follow [Semantic Versioning](https://semver.org/) (`major.minor.patch` and standard prereleases `alpha`, `beta`, `rc`) using `commit-and-tag-version` (configured in `.versionrc.json`) to bump `package.json` and `kiosk-satellite-plugin.json`, update `CHANGELOG.md`, and create `v*` tags (`npm run release`, `release:patch`, `release:minor`, `release:major`, `release:alpha`, `release:beta`, `release:rc`). Pushing a `v*` tag triggers `.github/workflows/release.yml` (automatically marking prerelease tags containing `-` as GitHub prereleases).
- **AI Transparency**: Keep AI usage disclosures accurate in `README.md` when adding AI-assisted workflows or generated assets.
