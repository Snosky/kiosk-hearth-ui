# Hearth UI — Design System Plugin for Kiosk Satellite

> **🤖 AI-Assisted Project**
>
> This project is developed with the help of **Artificial Intelligence (AI)** for architecture, code generation, UI/UX design tokens, localization, and documentation. All changes are reviewed, tested, and curated by human maintainers.

**Hearth UI** is an open-source, multilingual **Design System plugin** for **Kiosk Satellite** native dashboards. It brings together a curated collection of warm, tactile **skins (themes)**, **reusable native cards**, **voice skins**, and **dashboard enhancements** designed to elevate your Kiosk Assistant experience while remaining accessible to everyone.

Its visual identity is inherited from the **HomeAssitantAI** (*Maison Warm*) project: a modern, cozy **Warm Bento** aesthetic combining soft matte surfaces, subtle **Warm Glass** highlights, high-contrast typography, and organic color palettes.

---

## ✨ Key Features (Planned & In Progress)

### 🎨 1. Four Signature Skins (Auto Light & Dark)
Selectable directly in **Settings > Native Dashboards > User Interface > Skin**, featuring bundled **Plus Jakarta Sans** typography, **Warm Glass** depth on capable tablets, and automatic **Warm Matte** fallback on compact devices:

| Key | Name | Light Palette | Dark Palette |
| --- | --- | --- | --- |
| `walnut-honey` | **Walnut & Honey** | Oat linen `#f4f0e8` · Accent `#a86d28` | Matte walnut `#0d0b0a` · Accent `#dca255` |
| `nocturnal-plum` | **Nocturnal Plum** | Soft plum `#f5f2f4` · Accent `#7f4e71` | Nocturnal plum `#130f12` · Accent `#cb90b9` |
| `bronze-espresso` | **Bronze & Espresso** | Ivory parchment `#f6f2ec` · Accent `#9a6338` | Espresso `#12100e` · Accent `#d49b6a` |
| `warm-stone` | **Warm Stone** | Soft limestone `#f3f2ee` · Accent `#527268` | Warm slate `#101212` · Accent `#89b5a6` |

### 🧩 2. Reusable Native Cards (`dashboard.card`)
Modular, configurable cards built for any Home Assistant setup:
- **Thermostat** — Current temperature, optional icon/title, HVAC mode controls, and native climate setpoint sheet.
- **Clock & Weather** — 24h/12h localized clock, full date, and detailed weather conditions with adjustable text scale.
- **Status Pill & Badge** — Universal pill respecting native Kiosk Satellite actions, visibility, and sizing with dynamic entity state badges.
- **Media Player** — Rich Music Assistant / `media_player` card with artwork, transport controls, volume slider, and quick presets.
- **Alarm & PIN** — Alarm panel status and tactile native PIN keypad with open-sensor summary and countdown support.
- **Agenda** — Merged Today / Tomorrow calendar view (`calendar.get_events`) with color-coded indicators.
- **Dropdown & Dialog** — Tactile native `select`/`input_select` picker and configurable quick-control modal.
- **Reminders, Ambient & Sleep, Room Header, Bedtime Bar, Event Banner** — Generic, entity-driven building blocks adaptable to any room or device.

### 🎙️ 3. Voice Skin, Overlays & Extras
- **Organic Voice Skin (`voice.skin` + `voice.text`)** — Smooth, reactive audio wave with live transcription and Voice Match badge.
- **Mute Indicator Overlay** — Subtle, non-intrusive bottom light bar when the device microphone is muted.
- **Seasonal & Event Themes** — Optional calendar-driven subtle visual accents with automatic quiet mode at night.
- **Fleet Management Ready** — Per-device profile overrides for skins, entities, and quiet hours.

### 🌍 4. Public, Multilingual & Accessible
- **Multilingual (i18n)** — Designed from the ground up without hardcoded single-language strings or personal entities.
- **100% Offline** — Bundled fonts, icons, and assets with zero external CDN dependencies.
- **Touch-Friendly** — Minimum `44dp` touch targets, scalable typography, and high-contrast Light/Dark palettes.

---

## 🚀 Project Status

Hearth UI is currently in **initial setup**. The repository has been initialized with its core guidelines ([`AGENTS.md`](AGENTS.md)) and project structure plan.

---

## 🤖 Use of AI

This repository transparently uses **AI tools** (including LLM coding assistants) throughout its lifecycle:
- **Design & Architecture**: Structuring the Kiosk Satellite plugin, design tokens, and i18n architecture.
- **Implementation**: Generating and refactoring card templates, skin definitions, Kotlin/Java plugin code, and validation scripts.
- **Documentation**: Authoring and maintaining `README.md`, `AGENTS.md`, and contributor guides.

Contributions from both humans and AI-assisted workflows are welcome — please follow the conventions in [`AGENTS.md`](AGENTS.md).

---

## 📚 References

- [Kiosk Satellite Documentation](https://github.com/jxlarrea/kiosk-satellite/tree/main/docs)
  - [`native-dashboards.md`](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/native-dashboards.md)
  - [`plugins.md`](https://github.com/jxlarrea/kiosk-satellite/blob/main/docs/plugins.md)

---

## 📄 License

Licensed under **Apache-2.0** — see [`LICENSE`](LICENSE).
