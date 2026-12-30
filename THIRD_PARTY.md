# Third-party components

| Component | Licence | Use |
|---|---|---|
| AdGuard TSUrlFilter 6.0.4 | GPL-3.0-only | Build-time filter parser/converter |
| AdGuard Scriptlets 2.5.1 | GPL-3.0 | Scriptlet functions bundled in `rules/scriptlets-lib.js` |
| AdGuard Popup Blocker 2.5.117 | LGPL-3.0 | Document-start userscript |
| AdGuard Base filter 2.5.1.97 | GPL-3.0 | Network/cosmetic rules |
| AdGuard Mobile Ads filter 2.0.73.22 | GPL-3.0 | Network/cosmetic rules |
| AdGuard Popups filter 2.0.86.93 | GPL-3.0 | Popup/redirect rules |
| EasyList 202611040334 | GPL-3.0-or-later **or** CC-BY-SA-3.0-or-later (dual) | Ad rules |
| EasyPrivacy 202611040334 | GPL-3.0-or-later **or** CC-BY-SA-3.0-or-later (dual) | Tracker rules |
| uBlock Origin uAssets @ 0e4001b2 | GPL-3.0 | uBlock filters, Mobile, Badware, Privacy, Unbreak |
| Mozilla Public Suffix List | MPL-2.0 | Same-site / registrable-domain checks |
| Open Sans fonts (Popup Blocker UI) | Apache-2.0 | Bundled WOFF/WOFF2 |
| AndroidX WebKit 1.12.1 | Apache-2.0 | Document-start injection, asset loader |
| AndroidX Browser 1.8.0 | Apache-2.0 | Custom Tabs Chrome handoff |
| JUnit 4.13.2 | EPL-1.0 | Tests only |
| org.json 20231013 | JSON licence | Tests only |

EasyList/EasyPrivacy are dual-licensed (https://easylist.to/pages/licence.html). Clearway takes
the GPL-3.0-or-later leg, which matches this project's own licence, and carries the attribution
that licence requires: "The EasyList authors (https://easylist.to/)". The uBlock lists shipped here
are the five supplement lists (filters, mobile, badware, unbreak, privacy); three of them are
compiled in but switched off by default and can be enabled in Settings → Filter lists.

Licence texts are in `licenses/`. Upstream filter snapshots are in `upstream/`.
The compiled rule payload is a derivative of the GPL filter lists; this project
is distributed under GPL-3.0-or-later (see `LICENSE`).

AdGuard is a trademark of AdGuard Software Limited. This project is not
affiliated with or endorsed by AdGuard. It uses AdGuard's publicly released
open-source components and filter lists.
