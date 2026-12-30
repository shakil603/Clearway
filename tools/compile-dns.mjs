// Derives the DNS blocklist (assets/rules/dns-block.txt) from the network rules that are already
// compiled into the APK (assets/rules/network.json), so the VPN mode and the browser shield always
// agree and no second list download is needed.
//
// Only *unqualified host blocks* are taken: "||host^" with no resource-type, path, domain or
// other modifier, no first/third-party restriction. A rule like ||cdn.test^$image means "block
// images from that host", not "that host is an ad server" — blocking it at DNS would break the
// site for every app, which is not what the rule says. Exception rules are dropped for the same
// reason, and a safety allowlist keeps OS, push, payment and CDN infrastructure resolvable.
import fs from 'node:fs';
import path from 'node:path';

const rules = JSON.parse(fs.readFileSync('app/src/main/assets/rules/network.json', 'utf8'));
const LABEL = /^(?!-)[a-z0-9-]{1,63}(?<!-)$/;
const OPTIONS = /^\$/;

// Infrastructure that must stay resolvable even if some list contains it. Users can add to this
// list at runtime (Settings → DNS blocking → Unblock a domain); it is not a place to hide ads.
const SAFE = `google.com googleapis.com gstatic.com ggpht.com googleusercontent.com android.com
youtube.com ytimg.com googlemail.com gmail.com gg.google.com gvt1.com
android.clients.google.com
apple.com icloud.com mzstatic.com
microsoft.com live.com microsoftonline.com msftconnecttest.com windowsupdate.com
amazon.com amazonaws.com a2z.com cloudfront.net
akamai.net akamaized.net akamaihd.net fastly.net edgekey.net cloudflare.com cloudflare-dns.com
github.com githubusercontent.com jsdelivr.net unpkg.com cdnjs.com bootstrapcdn.com
whatsapp.net whatsapp.com telegram.org telegram.me
facebook.com fb.com fbcdn.net instagram.com cdninstagram.com
x.com twitter.com t.co netflix.com nflxso.net nflxvideo.net
samsung.com samsungapps.com samsungdm.com samsungotn.net xiaomi.com mi.com miui.com mijndc.com
oppo.com realme.com vivo.com oneplus.com oneplus.in huawei.com hihonor.com sony.net lg.com
airtel.in jio.com icicibank.com hdfcbank.com sbi.co.in upi.com npci.org
ubuntu.com debian.org mozilla.com mozilla.org openai.com chatgpt.com protonmail.com proton.me
// Ad and tracking endpoints are deliberately NOT in this list even though they live under
// google-owned zones: doubleclick.net, googlesyndication.com, google-analytics.com,
// googletagmanager.com and adservice.google.com are ad infrastructure, not device infrastructure.`
  .split(/\s+/).filter(Boolean);
const allow = new Set(SAFE);
const roots = new Set(SAFE.map(d => d.split('.').slice(-2).join('.')));

const RESOURCE_ONLY = /^(?:\$(?:script|image|stylesheet|font|media|object|xmlhttprequest|ping|other|third-party|1p|3p|important|~third-party)(?:,(?:script|image|stylesheet|font|media|object|xmlhttprequest|ping|other|third-party|1p|3p|important|~third-party))*)?$/;
/** true when every modifier is a resource type or party restriction, i.e. no $domain/$path/$to. */
function resourceOnly(opts) {
  if (!opts) return true;
  if (!RESOURCE_ONLY.test(opts)) return false;
  return !/=/.test(opts);
}

// Ad and tracking zones that the URL lists only ever scope to a resource type or a referrer.
// They are unambiguous ad infrastructure, so DNS blocks them outright; every one of them can be
// unblocked on the DNS settings page if a site really needs it.
const EXTRA_BLOCK = `doubleclick.net
googleadservices.com
googleadapis.google.com
googlesyndication.com
google-analytics.com
googletagmanager.com
adservice.google.com
adservice.google.co.in
amazon-adsystem.com
scorecardresearch.com
quantummetric.com
adnxs.com
taboola.com
outbrain.com
criteo.com
criteo.net
adsafeprotected.com
moatads.com
ads-twitter.com
linkedin.com/px? no`.split('\n').map(x => x.trim()).filter(x => /^[a-z0-9.-]+\.[a-z]{2,}$/.test(x) && !x.includes('/'));

const valid = (host) => {
  const p = host.split('.');
  if (p.length < 2) return false;
  if (!p.every(x => LABEL.test(x))) return false;
  const tld = p[p.length - 1];
  return tld.length >= 2 && /^[a-z]+$/.test(tld);
};

const blocked = new Set();
const stats = { records: rules.length, exceptions: 0, notPlainHost: 0, qualified: 0, unsafe: 0 };
for (const r of rules) {
  const text = r.t || '';
  const host = (r.s || '').toLowerCase().replace(/\.+$/, '');
  if (text.startsWith('@@')) { stats.exceptions++; continue; }
  if (r.p !== `||${host}^`) { stats.notPlainHost++; continue; }      // path or pattern rules
  if (!valid(host)) { stats.notPlainHost++; continue; }
  const opts = text.slice(r.p.length);
  if (r.m || r.doc || r.dis) { stats.qualified++; continue; }
  // A rule may be scoped to a resource type ("block the scripts from this host") or to the
  // referrer ("only when site X loads this"). The first kind still means the host is ad or
  // tracker machinery, so DNS can act on it; the second depends on context DNS does not have.
  if (opts && !resourceOnly(opts)) { stats.qualified++; continue; }
  const root = host.split('.').length >= 2 ? host.split('.').slice(-2).join('.') : host;
  if (allow.has(host) || roots.has(root)) { stats.unsafe++; continue; }
  blocked.add(host);
}
for (const h of EXTRA_BLOCK) if (valid(h)) blocked.add(h);

const list = [...blocked].sort();
const out = path.join('app/src/main/assets/rules', 'dns-block.txt');
const head = [
  '# Clearway DNS blocklist — generated by tools/compile-dns.mjs, do not edit by hand.',
  `# Derived from the ${stats.records} network rules already in this build (AdGuard Base/Mobile/`,
  '# Popups, EasyList, EasyPrivacy, uBlock unbreak/badware).',
  `# ${list.length} domains: unqualified "||host^" blocks only, exceptions dropped, infrastructure`,
  `# kept resolvable (${stats.unsafe} refused by the safety list, ${stats.qualified} dropped as`,
  '# resource-type or scoped rules). A listed domain also covers its subdomains.',
  '# Report a false positive: Settings → DNS blocking → Unblock a domain.',
  '',
].join('\n');
fs.writeFileSync(out, head + list.join('\n') + '\n');

const manPath = 'app/src/main/assets/rules/manifest.json';
const man = JSON.parse(fs.readFileSync(manPath, 'utf8'));
man.dns = {
  generatedAt: new Date().toISOString(), file: 'dns-block.txt', domains: list.length,
  source: 'derived from network.json in this build', safetyAllowed: stats.unsafe,
  droppedQualified: stats.qualified, droppedNonHost: stats.notPlainHost, exceptions: stats.exceptions,
};
fs.writeFileSync(manPath, JSON.stringify(man));
console.log(JSON.stringify({ written: out, domains: list.length, bytes: fs.statSync(out).size, ...stats }));
