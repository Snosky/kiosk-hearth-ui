# Hearth UI — Design System Plugin for Kiosk Satellite

> **🤖 AI-Assisted Project**
>
> This project is developed with the help of **Artificial Intelligence (AI)** for architecture, code generation, UI/UX design tokens, localization, and documentation. All changes are reviewed, tested, and curated by human maintainers.

**Hearth UI** is an open-source, multilingual **Design System plugin** for **Kiosk Satellite** native dashboards (**Kiosk Satellite `2026.12.45`+**). It provides a curated collection of warm, tactile **skins (themes)**, **reusable native cards**, **starter dashboard templates**, **Now Playing music visualizers**, **organic Voice Skins**, and **interactive native modals** designed to elevate your Kiosk Assistant experience while complementing Kiosk Satellite's built-in cards.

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

### 🧩 2. Reusable Native Cards (`dashboard.card`) & Starter Templates (`dashboard.template`)
Modular, per-card configurable cards built for any Home Assistant setup:
- **Hearth UI - Thermostat** — Current temperature, optional icon/title, responsive `xs`–`2xl` size variants, HVAC mode controls, and tactile native setpoint sheet (`openClimate`).
- **Hearth UI - Clock & Weather** — Localized Auto / 24h / 12h clock with optional seconds (`show_seconds`), selectable Kiosk Satellite native clock fonts (`clock_font`: Oswald, Rubik, Nunito, Inter, Roboto Slab, LCD, Casual, Mono), full date, and weather conditions pill with `dashboard.cards` visibility-aware updates.
- **Hearth UI - Dropdown** — Tactile native picker modal (`openDropdown`) for `input_select` and `select` entities with optional compact mode.
- **Hearth UI - Alarm & PIN** — Alarm panel status, configurable list of opening sensors (`openings`) rendered with Kiosk Satellite's adaptive fit-list (`Garage, Patio +2`), optional pause entity, and tactile native PIN keypad modal (`openAlarmKeypad`) with live entry/arming countdown.
- **Hearth UI - Agenda** — Auto-sizing (`rows: "auto"`) merged Today & Tomorrow calendar view with live Kiosk Satellite calendar chip colors (`calendars`), per-user privacy (`user.state`), per-card calendar selection (`getCardSettings`), and tap navigation (`ks://calendar/week`).
- **Hearth UI - Media Player** — Tactile media player supporting both Home Assistant `media_player` entities and **This kiosk's player** (`player.*` when left blank), with artwork background, progress bar, volume slider, and smart app/source title fallback.
- **Hearth UI - Queue** — Live playback queue (`player.queue`) with tap-to-play track switching and artwork thumbnails.
- **Hearth UI - QR Code** — 100% offline themed QR code generator (`CardRenderer` texture) with vertical and horizontal layouts, supporting URLs/text, Wi-Fi shorthand (`wifi:SSID;password[;WPA|WEP|nopass][;hidden]`), standard `WIFI:` payloads, vCards, and image entities/URLs.
- **Hearth UI - Tile / Button / Heading / Sensor / Text & Template / Button Bar** — Customizable Warm Bento building blocks with typography controls and semantic state variants.
- **Starter Dashboard Templates (`Start from template`)** — **Hearth UI - Tablet** (`1280×720`) and **Hearth UI - Compact** (`960×480`), auto-populated with your Home Assistant areas and entities and paired with the *Walnut & Honey* skin.

### 🎵 3. Now Playing Music Visualizers (`visualizer`)
Selectable in **Settings > Media Player > Visualizer** (Kiosk Satellite `2026.12.45`+):
- **Hearth UI - Ember Bars** — Mirrored tactile spectrum capsules with floating peak dots and a bass-reactive warm ember glow.
- **Hearth UI - Organic Wave** — Four layered audio-reactive ribbons bridging Hearth UI's organic Voice Skin aesthetic into Now Playing.
- Zero per-frame allocations, automatic layout/panel awareness (`stage.focus()`), and automatic idle halt on pause.

### 🎙️ 4. Four Themed Organic Voice Skin Plugins (`voice.skin` + `voice.text` + `voice.match`)
- One dedicated companion Voice Skin plugin per Hearth UI color theme so you can assign them independently to **Assistant 1** and **Assistant 2** (with zero palette settings):
  - `hearth-ui-voice-walnut-honey` — **Hearth UI - Walnut & Honey**
  - `hearth-ui-voice-nocturnal-plum` — **Hearth UI - Nocturnal Plum**
  - `hearth-ui-voice-bronze-espresso` — **Hearth UI - Bronze & Espresso**
  - `hearth-ui-voice-warm-stone` — **Hearth UI - Warm Stone**
- Smooth, reactive audio wave with live transcription, optional tool activity badge, **Voice Match speaker name & circular profile picture** (`getSpeakerPicture` with initial monogram fallback), **opaque full-screen fast path** (`OverlaySpec.opaque(true)` at 100% backdrop), and **companion screen** support.

### 🤝 5. Designed to Complement Native Kiosk Satellite Cards
Rather than duplicating features that Kiosk Satellite handles natively, Hearth UI skins automatically style and enhance Kiosk Satellite's built-in dashboard features:
- **Tile, Button & Heading skin templates** — Honor Kiosk Satellite's native `show_name`, `show_icon`, `show_state`, `icon_scale`, `alignment`, `vertical` / `square` layouts, `size.pad`, and **Colors and icons by state** (including `2026.12.45` **Flash** pulse/blink alerts).
- **Timers, To-do, Calendar & Energy Flow cards** — Native controls inherit Hearth UI colors, squircle corners, and Plus Jakarta Sans typography out of the box.
- **Return when idle & Dock alignment** — Compact Hearth UI cards work natively in aligned top/bottom/side docks and Compass navigation.
- **Badges, Entities, Glance, Cover, Pill & Mini Media Player** — Styled cohesively by all four Hearth UI skins without redundant plugin wrappers.

### 🌍 6. Public, Multilingual & Offline-First
- **Multilingual (i18n)** — English (`en`) and French (`fr`) bundled in `assets/i18n/`, with `Auto` language detection (Kiosk Satellite / device locale / Home Assistant language) or manual override.
- **100% Offline** — Bundled fonts, icons, and assets with zero external CDN dependencies.
- **Touch-Friendly** — Minimum `44dp` touch targets, scalable typography, and high-contrast Light/Dark palettes.

---

## 📱 QR Code Card Formats (`Hearth UI - QR Code`)

Enter any of the following in the **`Content (URL/Wi-Fi/vCard)`** field (rendered 100% offline), or leave it blank and configure **Image entity** / **Image URL** to display an existing QR image:

| Type | Example | Notes |
| --- | --- | --- |
| **URL / Text** | `https://example.com` | Any URL, `mailto:`, `tel:`, or plain text. |
| **Wi-Fi (shorthand)** | `wifi:MyNetwork;MyPassword` | Full syntax: `wifi:SSID;password[;WPA\|WEP\|nopass][;hidden]`. Defaults to `WPA` (or `nopass` when password is empty). |
| **Wi-Fi (standard)** | `WIFI:T:WPA;S:MyNetwork;P:MyPassword;;` | Use this form if the SSID or password contains `;` (escape `\`, `;`, `,`, `:`, `"` with `\`). Add `H:true;` before `;;` for hidden networks. |
| **vCard** | `BEGIN:VCARD\nVERSION:3.0\nFN:Jane Doe\nTEL:+15551234567\nEND:VCARD` | Standard vCard 3.0 contact payload. |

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
