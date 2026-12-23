# Hearth UI — Design System Plugin for Kiosk Satellite

> **🤖 AI-Assisted Project**
>
> This project is developed with the help of **Artificial Intelligence (AI)** for architecture, code generation, UI/UX design tokens, localization, and documentation. All changes are reviewed, tested, and curated by human maintainers.

**Hearth UI** is an open-source, multilingual **Design System plugin** for **Kiosk Satellite** native dashboards (**Kiosk Satellite `2026.12.12`+**). It provides a curated collection of warm, tactile **skins (themes)**, **reusable native cards**, an **organic Voice Skin**, and **interactive native modals** designed to elevate your Kiosk Assistant experience while complementing Kiosk Satellite's built-in cards.

Its visual identity is inherited from the **HomeAssitantAI** (*Maison Warm*) project: a modern, cozy **Warm Bento** aesthetic combining soft matte surfaces, subtle **Warm Glass** highlights, high-contrast typography, and organic color palettes.

---

## ✨ Included Features

### 🎨 1. Four Signature Skins (Auto Light & Dark)
Selectable directly in **Settings > Native Dashboards > User Interface > Skin**, featuring bundled **Plus Jakarta Sans** typography, **Warm Glass** depth on capable tablets, automatic **Warm Matte** fallback on compact devices, and full support for **Colors by state** (`2026.12.11`+):

| Key | Name | Light Palette | Dark Palette |
| --- | --- | --- | --- |
| `walnut-honey` | **Hearth UI - Walnut & Honey** | Oat linen `#f4f0e8` · Accent `#a86d28` | Matte walnut `#0d0b0a` · Accent `#dca255` |
| `nocturnal-plum` | **Hearth UI - Nocturnal Plum** | Soft plum `#f5f2f4` · Accent `#7f4e71` | Nocturnal plum `#130f12` · Accent `#cb90b9` |
| `bronze-espresso` | **Hearth UI - Bronze & Espresso** | Ivory parchment `#f6f2ec` · Accent `#9a6338` | Espresso `#12100e` · Accent `#d49b6a` |
| `warm-stone` | **Hearth UI - Warm Stone** | Soft limestone `#f3f2ee` · Accent `#527268` | Warm slate `#101212` · Accent `#89b5a6` |

### 🧩 2. Reusable Native Cards (`dashboard.card`)
Modular, per-card configurable cards built for any Home Assistant setup:
- **Hearth UI - Thermostat** — Current temperature, optional icon/title, responsive `xs`–`2xl` size variants, HVAC mode controls, and tactile native setpoint sheet (`openClimate`).
- **Hearth UI - Clock & Weather** — Localized Auto / 24h / 12h clock with optional seconds (`show_seconds`), full date, and weather conditions pill (temperature, condition, humidity, wind) with adjustable text scale (`font_scale`) and `dashboard.cards` visibility-aware updates.
- **Hearth UI - Dropdown** — Tactile native picker modal (`openDropdown`) for `input_select` and `select` entities with optional compact mode.
- **Hearth UI - Alarm & PIN** — Alarm panel status, configurable list of opening sensors (`openings`) rendered with Kiosk Satellite's adaptive fit-list (`Garage, Patio +2`), optional pause entity, and tactile native PIN keypad modal (`openAlarmKeypad`) with live entry/arming countdown.
- **Hearth UI - Agenda** — Auto-sizing (`rows: "auto"`) merged Today & Tomorrow calendar view (auto-discovers Home Assistant calendars) with color dots and tap navigation (`ks://calendar/week`).
- **Hearth UI - Tile** — Customizable entity tile (horizontal/vertical layout, level progress bar, explicit icon/title/state sizes, alignment, weight, line height, letter spacing, and theme-harmonized semantic color variants with state rules).
- **Hearth UI - Button** — Tactile customizable button (vertical/horizontal layout, fan spin animation, optional state line, full typography controls, and semantic color variants with state rules).
- **Hearth UI - Heading** — Section heading with optional icon, subtitle, right-side badge (`{{ }}` template ready), surface style (`none` / `divider` / `pill` / `card`), typography controls, and semantic color variants.
- **Hearth UI - Sensor** — Highlighted sensor value card (stacked/compact layout, unit toggle, decimal rounding, optional `last_changed`/custom subtitle, linear min/max gauge bar, typography controls, and semantic state rules).
- **Hearth UI - Text & Template** — Auto-sizing (`rows: "auto"`) free text or multiline Home Assistant `{{ }}` template card with optional icon/title header, full typography controls, and semantic color variants.

### 🎙️ 3. Four Themed Organic Voice Skin Plugins (`voice.skin` + `voice.text` + `voice.match`)
- One dedicated companion Voice Skin plugin per Hearth UI color theme so you can assign them independently to **Assistant 1** and **Assistant 2** (with zero palette settings):
  - `hearth-ui-voice-walnut-honey` — **Hearth UI - Walnut & Honey**
  - `hearth-ui-voice-nocturnal-plum` — **Hearth UI - Nocturnal Plum**
  - `hearth-ui-voice-bronze-espresso` — **Hearth UI - Bronze & Espresso**
  - `hearth-ui-voice-warm-stone` — **Hearth UI - Warm Stone**
- Smooth, reactive audio wave with live transcription, optional tool activity badge, and native Voice Match speaker badge (follows Kiosk Satellite's *Show who is talking* setting).

### 🤝 4. Designed to Complement Native Kiosk Satellite Cards
Rather than duplicating features that Kiosk Satellite handles natively, Hearth UI skins automatically style and enhance Kiosk Satellite's built-in dashboard features:
- **Timers card (`2026.12.11`+)** — Native Bar / Fill / Ring / Flip Clock styles, quick timers, and Audio-only mode inherit Hearth UI colors, corners, and typography out of the box.
- **Colors by state (`2026.12.11`+)** — Hearth UI's Tile and Button skin templates honor conditional icon and background colors across active, off, closed, and unavailable states.
- **Return when idle & Dock alignment (`2026.12.12`+)** — Compact Hearth UI cards work natively in aligned top/bottom/side docks and dashboards with automatic idle return.
- **Badges, Entities, Glance, Cover, Pill & Media Player** — Styled cohesively by all four Hearth UI skins without redundant plugin wrappers.

### 🌍 5. Public, Multilingual & Offline-First
- **Multilingual (i18n)** — English (`en`) and French (`fr`) bundled in `assets/i18n/`, with `Auto` language detection (Kiosk Satellite / device locale / Home Assistant language) or manual override.
- **100% Offline** — Bundled fonts, icons, and assets with zero external CDN dependencies.
- **Touch-Friendly** — Minimum `44dp` touch targets, scalable typography, and high-contrast Light/Dark palettes.

---

## 🛠️ Development & Verification

```bash
# Run manifest/asset/i18n validation and Python + Java unit tests
python3 tools/test.py

# Build the installable Kiosk Satellite plugin archive
python3 tools/build.py
```

---

## 🤖 Use of AI

This repository transparently uses **AI tools** (including LLM coding assistants) throughout its lifecycle:
- **Design & Architecture**: Structuring the Kiosk Satellite plugin, design tokens, and i18n architecture.
- **Implementation**: Generating and refactoring card templates, skin definitions, Java plugin code, and validation scripts.
- **Documentation**: Authoring and maintaining `README.md`, `AGENTS.md`, and contributor guides.

Contributions from both humans and AI-assisted workflows are welcome — please follow the conventions in [`AGENTS.md`](AGENTS.md).

---

## 📚 References

- [Kiosk Satellite Releases & Documentation](https://github.com/jxlarrea/kiosk-satellite/tree/main/docs)
  - [`native-dashboards.md`](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/native-dashboards.md)
  - [`plugins.md`](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/plugins.md)
- [Kiosk Satellite Plugin SDK](https://github.com/jxlarrea/kiosk-satellite-plugins)

---

## 📄 License

Licensed under **Apache-2.0** — see [`LICENSE`](LICENSE).
