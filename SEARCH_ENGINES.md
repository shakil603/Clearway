# Search engines

Clearway 1.2.0 ships a registry of 26 engines. "Open source" refers to the engine
software, not necessarily the upstream indexes a metasearch engine queries.
Proprietary privacy engines are listed separately and labelled.

## Open source — public instances

| Engine | Licence | Default endpoint |
|---|---|---|
| SearXNG · searx.be | AGPL-3.0 | https://searx.be/search?q=%s |
| SearXNG · baresearch.org | AGPL-3.0 | https://baresearch.org/search?q=%s |
| SearXNG · search.inetol.net | AGPL-3.0 | https://search.inetol.net/search?q=%s |
| SearXNG · priv.au | AGPL-3.0 | https://priv.au/search?q=%s |
| SearXNG · paulgo.io | AGPL-3.0 | https://paulgo.io/search?q=%s |
| MetaGer | AGPL-3.0 | https://metager.org/meta/meta.ger3?eingabe=%s |
| Marginalia Search | AGPL-3.0 | https://marginalia-search.com/search?query=%s |
| Mwmbl | AGPL-3.0 | https://mwmbl.org/?q=%s |
| Wiby | GPL-2.0 | https://wiby.me/?q=%s |
| 4get | AGPL-3.0-only | https://4get.ca/web?s=%s |

Public metasearch instances are volunteer-run. They rate-limit (HTTP 429), block
automated clients (HTTP 403), or go offline. Use the per-row **Test** action before
relying on one, and keep a fallback engine selected.

## Open source — self-hosted templates

These default to `localhost` and require your own server. Long-press the row and
choose **Set instance** to point at your deployment.

| Engine | Licence | Default template |
|---|---|---|
| LibreY | AGPL-3.0 | http://localhost:8080/search.php?q=%s |
| Whoogle | MIT | http://localhost:5000/search?q=%s |
| YaCy | GPL-2.0-or-later | http://localhost:8090/yacysearch.html?query=%s |
| Araa | AGPL-3.0 | http://localhost:8000/search?q=%s |
| LibreX | AGPL-3.0 | http://localhost:8080/search.php?q=%s |
| Stract | AGPL-3.0 | http://localhost:3000/search?q=%s |
| degoog | AGPL-3.0 | http://localhost:4444/search?q=%s |

Whoogle upstream is archived. Stract's public service is offline and upstream is
archived. They remain as self-hosted templates for existing deployments.

## Privacy focused (proprietary)

DuckDuckGo, DuckDuckGo Lite, Brave Search, Startpage, Mojeek, Qwant.

## Mainstream

Google, Bing, Wikipedia.

## Custom

Settings → Search engine → Custom accepts any `http(s)` URL containing `%s`.
If `%s` is omitted, `?q=%s` is appended. An optional suggestion URL with `%s` can
also be set. `javascript:`, `data:` and non-http schemes are rejected.

## Reachability snapshot (build time, 2026-11-01)

Checked with a Chrome mobile User-Agent from the build sandbox. This is not a
guarantee of availability from your network or device.

| Endpoint | HTTP |
|---|---|
| searx.be | 200 |
| baresearch.org | 200 |
| search.inetol.net | 200 |
| priv.au | 429 |
| paulgo.io | 429 |
| metager.org (follow redirect) | 200 |
| marginalia-search.com | 200 |
| mwmbl.org (follow redirect) | 200 |
| wiby.me | 200 |
| 4get.ca | 200 |
| duckduckgo.com | 200 |
| search.brave.com | 200 |
| startpage.com | 200 |
| google.com | 200 |
| qwant.com | 200 |
| mojeek.com | 403 |

## Image search

The camera button does not hard-code any service. It uses the engine you selected, or an
explicit override in Settings → Image search. Engines that cannot search by image are
reported as such instead of being silently replaced by Google.
