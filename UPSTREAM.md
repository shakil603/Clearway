# Upstream provenance — rule payload compiled into 1.3.0

Every number below is read from `app/src/main/assets/rules/manifest.json`, which
`tools/compile-rules.mjs` writes while building the payload. Reproduce with:
`cd tools && npm ci && UPSTREAM_DIR=../upstream node compile-rules.mjs`.
Generated: 2026-11-04T04:58:44.370Z · parser @adguard/tsurlfilter · scriptlets 2.5.1

| List | id | version | parsed | emitted | duplicates dropped | default | rules |
|---|---|---|---:|---:|---:|---|---:|
| AdGuard Base filter | 2 | 2.5.1.97 | 50,139 | 47,201 | 385 | on | 3,094,541 B |
| AdGuard Mobile Ads filter | 11 | 2.0.73.22 | 8,713 | 7,797 | 34 | on | 580,323 B |
| AdGuard Popups filter | 19 | 2.0.86.93 | 11,097 | 10,642 | 32 | on | 751,483 B |
| EasyList | 201 | 202611040334 | 48,555 | 48,344 | 28,914 | on | 2,054,786 B |
| EasyPrivacy | 202 | 202611040334 | 56,349 | 56,345 | 112 | on | 1,512,626 B |
| uBlock filters | 101 | — | 5,883 | 5,682 | 124 | off | 471,564 B |
| uBlock filters - Mobile | 102 | — | 90 | 81 | 3 | off | 20,903 B |
| uBlock filters - Privacy | 104 | — | 1,450 | 1,214 | 17 | off | 184,832 B |
| uBlock filters - Badware risks | 103 | — | 4,795 | 4,782 | 14 | on | 272,442 B |
| uBlock filters - Unbreak | 105 | — | 2,431 | 2,174 | 56 | on | 281,805 B |

**Payload:** 127,330 network + 47,980 cosmetic + 8,920 scriptlet rules (93 scriptlet functions).
**Dropped while compiling:** 29,691 exact-duplicate rule texts, 32 removed by `$badfilter`, 1,958 using options this engine cannot honour, 2,951 unsupported constructs, 1 parser conversion error(s).
**Refused at load time by the app:** 0 unconditional allowlist rules (the engine rejects them; see below).

## Per-list provenance

- **AdGuard Base filter** — `adguard-filter-2.txt`, 3,094,541 bytes, SHA-256 `3c7a49a90ee979e80b2de4cc2b46c3e332e44c7fcb85e8c01f1594f86871e6f6`
  - source: filters.adtidy.org/android/filters/2_optimized.txt · repo AdguardTeam/AdguardFilters @ 28fbbe753eefb459f4044c599d4e98de2155f39a
  - header version: 2.5.1.97
  - licence: GPL-3.0 (the lists themselves are CC-BY-SA-3.0/4.0 per AdGuard policy; the app is GPL so both legs are satisfied)
- **AdGuard Mobile Ads filter** — `adguard-filter-11.txt`, 580,323 bytes, SHA-256 `6040e643d3fd9913de07f82ae70aea778c9e146f25dcf842db86ca473d8c62b1`
  - source: filters.adtidy.org/android/filters/11_optimized.txt · repo AdguardTeam/AdguardFilters @ 28fbbe753eefb459f4044c599d4e98de2155f39a
  - header version: 2.0.73.22
  - licence: GPL-3.0 (the lists themselves are CC-BY-SA-3.0/4.0 per AdGuard policy; the app is GPL so both legs are satisfied)
- **AdGuard Popups filter** — `adguard-filter-19.txt`, 751,483 bytes, SHA-256 `56f6fc62696811794c3b5fecf97f65da6e386d9e2bab02f9e11e33004fc88c48`
  - source: filters.adtidy.org/android/filters/19_optimized.txt · repo AdguardTeam/AdguardFilters @ 28fbbe753eefb459f4044c599d4e98de2155f39a
  - header version: 2.0.86.93
  - licence: GPL-3.0 (the lists themselves are CC-BY-SA-3.0/4.0 per AdGuard policy; the app is GPL so both legs are satisfied)
- **EasyList** — `easylist.txt`, 2,054,786 bytes, SHA-256 `6d315a94250b32a4486d6eb0abb9016c4b23850cfb4fefb23f310ad104d56631`
  - source: easylist.to/easylist/easylist.txt · repo easylist/easylist @ d10e243961fdf96f6e7e6c30d862055907e427ea
  - header version: 202611040334
  - homepage: https://easylist.to/
  - licence: dual GPL-3.0-or-later OR CC-BY-SA-3.0-or-later (https://easylist.to/pages/licence.html). Clearway takes the GPL-3.0 leg and gives the required attribution: "The EasyList authors (https://easylist.to/)"
- **EasyPrivacy** — `easyprivacy.txt`, 1,512,626 bytes, SHA-256 `b976d2a46d278854dd5417eaf63e8dbace2f9d08065bc9850571f0ef385b902f`
  - source: easylist.to/easylist/easyprivacy.txt · repo easylist/easylist @ d10e243961fdf96f6e7e6c30d862055907e427ea
  - header version: 202611040334
  - homepage: https://easylist.to/
  - licence: dual GPL-3.0-or-later OR CC-BY-SA-3.0-or-later (https://easylist.to/pages/licence.html). Clearway takes the GPL-3.0 leg and gives the required attribution: "The EasyList authors (https://easylist.to/)"
- **uBlock filters** — `ubo-filters.txt`, 471,564 bytes, SHA-256 `4fb7820d6339b0a277e3f02ae00a7f44df662a15e468e0356ed36f953885bef7`
  - source: raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt · repo uBlockOrigin/uAssets @ 0e4001b2ba6f494228ea68726059caa9991505e5
  - homepage: https://github.com/uBlockOrigin/uAssets
  - header licence: https://github.com/uBlockOrigin/uAssets/blob/master/LICENSE
  - licence: GPL-3.0
- **uBlock filters - Mobile** — `ubo-filters-mobile.txt`, 20,903 bytes, SHA-256 `d47b240a3305d4ff5d401dbe13297cac4500cb60c4758b46e33cc118e6cbe81e`
  - source: raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters-mobile.txt · repo uBlockOrigin/uAssets @ 0e4001b2ba6f494228ea68726059caa9991505e5
  - homepage: https://github.com/uBlockOrigin/uAssets
  - header licence: https://github.com/uBlockOrigin/uAssets/blob/master/LICENSE
  - licence: GPL-3.0
- **uBlock filters - Privacy** — `ubo-privacy.txt`, 184,832 bytes, SHA-256 `45aecb4494e5ef37c5c8a433a368d140904063c5b5aa5a94a79ee5347b4023fe`
  - source: raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/privacy.txt · repo uBlockOrigin/uAssets @ 0e4001b2ba6f494228ea68726059caa9991505e5
  - homepage: https://github.com/uBlockOrigin/uAssets
  - header licence: https://github.com/uBlockOrigin/uAssets/blob/master/LICENSE
  - licence: GPL-3.0
- **uBlock filters - Badware risks** — `ubo-badware.txt`, 272,442 bytes, SHA-256 `7613cf934fde8dd1bdd0f064f792991a84d79301f3e4da5ec811c0cdedfd4033`
  - source: raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/badware.txt · repo uBlockOrigin/uAssets @ 0e4001b2ba6f494228ea68726059caa9991505e5
  - homepage: https://github.com/uBlockOrigin/uAssets
  - header licence: https://github.com/uBlockOrigin/uAssets/blob/master/LICENSE
  - licence: GPL-3.0
- **uBlock filters - Unbreak** — `ubo-unbreak.txt`, 281,805 bytes, SHA-256 `47e51339af066019b24c0c6018240ee6796cfcb9978cd64a20e586e9f455f9c0`
  - source: raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/unbreak.txt · repo uBlockOrigin/uAssets @ 0e4001b2ba6f494228ea68726059caa9991505e5
  - homepage: https://github.com/uBlockOrigin/uAssets
  - header licence: https://github.com/uBlockOrigin/uAssets/blob/master/LICENSE
  - licence: GPL-3.0

## Rules we refuse, and why

`$app=` and `$stealth=` restrict a rule to a named Android app or an AdGuard network-stack
feature. This engine has neither. Keeping such a rule after stripping the option makes it
*broader* than the author intended, and for four exception rules that was fatal:
`@@*$app=com.kakao.talk,stealth=dpi` (and its siblings) compiled into "allow every request,
highest priority", which outranked **every blocking rule in the payload** — the blocker was
switched off by its own allowlist. The compiler now drops any rule carrying an option it
cannot model, and `FilterEngine` additionally refuses to load an unconditional allow rule.

Dropped by option: `$Extension` 12, `$Header` 1, `$Hls` 6, `$JsonPrune` 29, `$Method` 15, `$Network` 70, `$Stealth` 1,180, `$app` 645.

Still intentionally unsupported (see `LIMITATIONS.md`): procedural/extended-CSS cosmetic
selectors, `trusted-*` scriptlets, arbitrary JS injection, HTML filtering, `$csp`, `$replace`,
header modification. Those rules are dropped, never broadened.

## Also bundled

- AdGuard Popup Blocker userscript: 399,725 bytes, SHA-256 `892ebe701e929c267b10d5ad0700ec3e8112cd91bf90250ef004c2d9f3a82870`
- Mozilla Public Suffix List: 338,012 bytes
- AdGuard TSUrlFilter 6.0.4 (build time only), AdGuard Scriptlets 2.5.1 (build time; functions are inlined)
