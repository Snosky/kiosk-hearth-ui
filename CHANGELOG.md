# Changelog

All notable changes to **Hearth UI** will be documented in this file.

This project adheres to [Semantic Versioning](https://semver.org/) and [Conventional Commits](https://www.conventionalcommits.org/).

## <small>0.12.2-beta.0 (2026-12-31)</small>

* fix(cards): fix media-player auto-height stack and flex layout ([65d50c7](https://github.com/Snosky/kiosk-hearth-ui/commit/65d50c7))
* docs(cards): document QR code Wi-Fi shorthand and add content placeholder ([d807c65](https://github.com/Snosky/kiosk-hearth-ui/commit/d807c65))

## 0.12.0 (2026-12-31)

* docs: update README for Kiosk Satellite 2026.12.45 features ([7c5df0c](https://github.com/Snosky/kiosk-hearth-ui/commit/7c5df0c))
* feat(cards): add Now Playing music visualizers (Ember Bars and Organic Wave) ([d90457e](https://github.com/Snosky/kiosk-hearth-ui/commit/d90457e))
* feat(cards): upgrade Agenda, Media Player, Clock font, and skin card looks ([6a7c6cc](https://github.com/Snosky/kiosk-hearth-ui/commit/6a7c6cc))
* feat(skins): add starter dashboard templates and target Kiosk Satellite 2026.12.45 ([5902f8b](https://github.com/Snosky/kiosk-hearth-ui/commit/5902f8b))
* feat(tools): enforce UTF-8 javac, template checks, and capability minAppVersion ([88cf3f7](https://github.com/Snosky/kiosk-hearth-ui/commit/88cf3f7))
* feat(voice): add Voice Match profile picture, opaque fast path, and companion support ([915cc05](https://github.com/Snosky/kiosk-hearth-ui/commit/915cc05))
* chore(sdk): sync Kiosk Satellite SDK 1 interfaces to 2026.12.45 ([1ea033f](https://github.com/Snosky/kiosk-hearth-ui/commit/1ea033f))

## 0.11.0 (2026-12-25)

* feat(cards): redesign media-player with balanced bento layout and artwork_bg ([3870751](https://github.com/Snosky/kiosk-hearth-ui/commit/3870751))

## 0.10.0 (2026-12-24)

* feat(cards): add inline QR code card ([d789a88](https://github.com/Snosky/kiosk-hearth-ui/commit/d789a88))
* test: enforce valid dashboard card groups in manifest ([3dd65d8](https://github.com/Snosky/kiosk-hearth-ui/commit/3dd65d8))

## 0.9.0 (2026-12-23)

* feat!: split themed voice skins into companion plugins ([33af5a9](https://github.com/Snosky/kiosk-hearth-ui/commit/33af5a9))

## 0.8.0 (2026-12-23)

* feat(cards): add media-player card with touch volume slider ([8e7ac7e](https://github.com/Snosky/kiosk-hearth-ui/commit/8e7ac7e))

## 0.7.0 (2026-12-23)

* refactor!: simplify plugin settings and use native voice.match ([7e2a382](https://github.com/Snosky/kiosk-hearth-ui/commit/7e2a382))

## 0.6.0 (2026-12-23)

* feat(cards): add Hearth UI - Button Bar card with content-sized buttons ([99415ea](https://github.com/Snosky/kiosk-hearth-ui/commit/99415ea))

## 0.5.0 (2026-12-23)

* feat(cards): turn thermostat into standalone inline temperature control card ([0bdf7b6](https://github.com/Snosky/kiosk-hearth-ui/commit/0bdf7b6))

## 0.4.0 (2026-12-23)

* feat(cards): turn alarm card into standalone inline keypad with toggleable options ([13aa06b](https://github.com/Snosky/kiosk-hearth-ui/commit/13aa06b))

## 0.3.0 (2026-12-23)

* feat(cards): add xs-2xl responsive size variants to Hearth UI Thermostat ([3dcf71f](https://github.com/Snosky/kiosk-hearth-ui/commit/3dcf71f))
* feat(cards): update cards for native text scale, calendar filter, and new customizable cards ([7d916d3](https://github.com/Snosky/kiosk-hearth-ui/commit/7d916d3))
* feat(tools): enforce 64KB card template limit and minify card JSON in build ([ce2f9e4](https://github.com/Snosky/kiosk-hearth-ui/commit/ce2f9e4))

## 0.2.0 (2026-12-09)

* feat(cards): add auto-discovering AgendaController ([de7848c](https://github.com/Snosky/kiosk-hearth-ui/commit/de7848c))
* feat(cards): add five generic Hearth UI dashboard cards and wire plugin runtime ([36a2e10](https://github.com/Snosky/kiosk-hearth-ui/commit/36a2e10))
* feat(ha): add MiniJson and HaServiceClient helpers ([dfc3163](https://github.com/Snosky/kiosk-hearth-ui/commit/dfc3163))
* feat(i18n): add card and modal localization keys and data.i18n helper ([6b24cbd](https://github.com/Snosky/kiosk-hearth-ui/commit/6b24cbd))
* feat(overlay): add native Dropdown, Climate, and AlarmKeypad modal views ([ff68224](https://github.com/Snosky/kiosk-hearth-ui/commit/ff68224))

## 0.1.0 (2026-12-09)

* feat(skins): import and rename the four Hearth UI dashboard skins ([6fb4822](https://github.com/Snosky/kiosk-hearth-ui/commit/6fb4822))
* feat(tools): add plugin manifest, i18n, build tools, and unit tests ([0bf11aa](https://github.com/Snosky/kiosk-hearth-ui/commit/0bf11aa))
* feat(tools): enforce Hearth UI prefix for cards and skins ([04acc83](https://github.com/Snosky/kiosk-hearth-ui/commit/04acc83))
* feat(voice-skin): import and internationalize Hearth UI voice skin ([b9e0321](https://github.com/Snosky/kiosk-hearth-ui/commit/b9e0321))
* docs: add AGENTS.md, README.md, LICENSE, and .gitignore ([7559e39](https://github.com/Snosky/kiosk-hearth-ui/commit/7559e39))
* docs: require Hearth UI prefix for cards and skins ([dc826e2](https://github.com/Snosky/kiosk-hearth-ui/commit/dc826e2))
* chore(deps): configure commitlint, husky, and release tooling ([1c00c44](https://github.com/Snosky/kiosk-hearth-ui/commit/1c00c44))
* chore(release): align release scripts and docs with standard SemVer ([1140690](https://github.com/Snosky/kiosk-hearth-ui/commit/1140690))
* ci: add GitHub Actions CI, release, and Dependabot workflows ([e785e0a](https://github.com/Snosky/kiosk-hearth-ui/commit/e785e0a))

# Changelog

All notable changes to **Hearth UI** will be documented in this file.

This project adheres to [Semantic Versioning](https://semver.org/) and [Conventional Commits](https://www.conventionalcommits.org/).
