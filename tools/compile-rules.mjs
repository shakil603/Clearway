#!/usr/bin/env node
// Build-time compiler: AdGuard TSUrlFilter parses/converts AdGuard + uBO filter
// syntax; AdGuard Scriptlets supplies the scriptlet functions. Output is a compact
// JSON payload consumed by the Android app. No remote code is fetched at runtime.
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import {
  setConfiguration, FilterList, RuleFactory, NetworkRule, CosmeticRule,
  NetworkRuleOption, RequestType,
} from '@adguard/tsurlfilter';
import { scriptlets, SCRIPTLETS_VERSION } from '@adguard/scriptlets';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const upstream = process.env.UPSTREAM_DIR || '/home/user/adguard-upstream';
const out = path.join(root, 'app/src/main/assets/rules');
fs.mkdirSync(out, { recursive: true });
setConfiguration({ engine: 'extension', version: '1.0.0', verbose: false });

const FILTERS = [
  // AdGuard's own lists first: they win de-duplication ties because they carry the
  // anti-adblock and scriptlet rules this engine understands best.
  { id: 2,   file: 'adguard-filter-2.txt',  name: 'AdGuard Base filter', on: true },
  { id: 11,  file: 'adguard-filter-11.txt', name: 'AdGuard Mobile Ads filter', on: true },
  { id: 19,  file: 'adguard-filter-19.txt', name: 'AdGuard Popups filter', on: true },
  // EasyList / EasyPrivacy are added explicitly. The "optimized" AdGuard Base is
  // EasyList-derived but 62% of EasyList's unique rules and 99% of EasyPrivacy's are
  // not in it, so listing them separately measurably widens coverage.
  { id: 201, file: 'easylist.txt',    name: 'EasyList', on: true },
  { id: 202, file: 'easyprivacy.txt', name: 'EasyPrivacy', on: true },
  // uBlock Origin's supplementary lists. These are not ad lists: "Unbreak" is mostly
  // allowlist rules and "Badware risks" is malware domains. Kept available, off by
  // default for the three that duplicate AdGuard/EasyList coverage.
  { id: 101, file: 'ubo-filters.txt',        name: 'uBlock filters', on: false },
  { id: 102, file: 'ubo-filters-mobile.txt', name: 'uBlock filters - Mobile', on: false },
  { id: 104, file: 'ubo-privacy.txt',        name: 'uBlock filters - Privacy', on: false },
  { id: 103, file: 'ubo-badware.txt',        name: 'uBlock filters - Badware risks', on: true },
  { id: 105, file: 'ubo-unbreak.txt',        name: 'uBlock filters - Unbreak', on: true },
];

const net = [];
const cosmetic = [];
const scriptletRules = [];
const badfilters = new Set();
const scriptletNames = new Set();
const stats = { inputLines: 0, parsed: 0, skipped: 0, conversionErrors: 0, duplicateRules: 0,
  unsupportedOptionRules: 0 };
// Options this engine cannot honour. Stripping one makes a rule BROADER than the list
// author intended, and for an exception rule that is fatal: four app-scoped allow rules
// (`@@*$app=com.kakao.talk,stealth=dpi`) used to compile into "allow every request with
// top priority", which silently switched off every other rule in the payload.
const UNSUPPORTED_OPTIONS = ['Extension', 'Stealth', 'Csp', 'Replace', 'Cookie', 'RemoveParam',
  'RemoveHeader', 'JsonPrune', 'Hls', 'Network', 'Client', 'DnsRewrite', 'DnsType', 'Ctag',
  'Method', 'Permissions', 'Header', 'Urltransform'];
const APP_MODIFIER = /(?:^|[$,])~?\s*app=/i;
const droppedByOption = {};
function dropUnsupported(r, text, stats) {
  let hit = null;
  for (const name of UNSUPPORTED_OPTIONS) {
    if (opt(r, NetworkRuleOption[name]) || optDis(r, NetworkRuleOption[name])) { hit = name; break; }
  }
  if (!hit && APP_MODIFIER.test(text)) hit = 'app';
  if (!hit) return false;
  stats.unsupportedOptionRules++;
  droppedByOption[hit] = (droppedByOption[hit] || 0) + 1;
  return true;
}
// One rule text is compiled once, no matter how many lists ship it. Without this the
// payload would store EasyList/AdGuard duplicates twice and slow down startup.
const seenText = new Set();
const sha256 = (b) => crypto.createHash('sha256').update(b).digest('hex');
const manifestFilters = [];

function opt(r, o) { try { return r.isOptionEnabled(o); } catch { return false; } }
function optDis(r, o) { try { return r.isOptionDisabled(o); } catch { return false; } }
function arr(a) { return a && a.length ? a : undefined; }

function handleNetwork(r, filterId) {
  const text = r.getText() || '';
  if (opt(r, NetworkRuleOption.Badfilter)) {
    badfilters.add(text.replace(/\$badfilter,?/g, '$').replace(/,\$/g, '$').replace(/\$$/, '').trim());
    return;
  }
  // Only redirect is accepted among "unsafe" advanced modifiers. Replace, CSP,
  // removeparam, header rewriting, etc. are intentionally not implemented.
  if (r.isUnsafe() && !opt(r, NetworkRuleOption.Redirect)) { stats.skipped++; return; }
  const advanced = r.getAdvancedModifier();
  if (advanced && !opt(r, NetworkRuleOption.Redirect) && !opt(r, NetworkRuleOption.Popup)) {
    stats.skipped++; return;
  }
  if (dropUnsupported(r, text, stats)) return;
  const third = opt(r, NetworkRuleOption.ThirdParty) ? 1 : (optDis(r, NetworkRuleOption.ThirdParty) ? -1 : 0);
  const item = {
    t: text,
    f: filterId,
    p: r.getPattern(),
    s: r.getShortcut(),
    a: r.isAllowlist() ? 1 : 0,
    i: opt(r, NetworkRuleOption.Important) ? 1 : 0,
    m: opt(r, NetworkRuleOption.MatchCase) ? 1 : 0,
    tp: third,
    pr: r.getPermittedRequestTypes() || 0,
    rr: r.getRestrictedRequestTypes() || 0,
    pd: arr(r.getPermittedDomains()),
    rd: arr(r.getRestrictedDomains()),
    da: arr(r.getDenyAllowDomains()),
    to: arr(r.getPermittedToDomains()),
    rto: arr(r.getRestrictedToDomains()),
    pop: opt(r, NetworkRuleOption.Popup) ? 1 : 0,
    red: opt(r, NetworkRuleOption.Redirect) ? r.getAdvancedModifierValue() : undefined,
    eh: opt(r, NetworkRuleOption.Elemhide) ? 1 : 0,
    gh: opt(r, NetworkRuleOption.Generichide) ? 1 : 0,
    sh: opt(r, NetworkRuleOption.Specifichide) ? 1 : 0,
    gb: opt(r, NetworkRuleOption.Genericblock) ? 1 : 0,
    ji: opt(r, NetworkRuleOption.Jsinject) ? 1 : 0,
    ub: opt(r, NetworkRuleOption.Urlblock) ? 1 : 0,
    ct: opt(r, NetworkRuleOption.Content) ? 1 : 0,
    doc: r.isDocumentLevelAllowlistRule() ? 1 : 0,
    dis: r.isFilteringDisabled() ? 1 : 0,
    re: r.isRegexRule() ? 1 : 0,
    w: r.getPriorityWeight(),
  };
  net.push(item);
}

const PROCEDURAL = /:(has-text|xpath|matches-css|matches-property|upward|remove|contains|if|if-not|min-text-length|nth-ancestor)\(|\:(?:not|is|where)\([^)]*:(?:has-text|xpath|upward)/i;

function handleCosmetic(r, filterId) {
  const type = r.getType();
  const content = r.getContent();
  const base = {
    f: filterId,
    pd: arr(r.getPermittedDomains()),
    rd: arr(r.getRestrictedDomains()),
    a: r.isAllowlist() ? 1 : 0,
  };
  if (type === 'ElementHidingRule') {
    if (PROCEDURAL.test(content)) { stats.skipped++; return; }
    cosmetic.push({ ...base, k: 'h', c: content });
  } else if (type === 'CssInjectionRule') {
    if (PROCEDURAL.test(content)) { stats.skipped++; return; }
    cosmetic.push({ ...base, k: 'c', c: content });
  } else if (type === 'ScriptletInjectionRule') {
    const params = r.scriptletParams;
    const name = params?.name;
    if (!name || name.startsWith('trusted-')) { stats.skipped++; return; }
    const args = params.args || [];
    scriptletNames.add(name);
    scriptletRules.push({ ...base, n: name, g: args });
  } else {
    // Arbitrary JS injection and HTML filtering are not executed by this app.
    stats.skipped++;
  }
}

for (const f of FILTERS) {
  const file = path.join(upstream, f.file);
  const raw = fs.readFileSync(file, 'utf8');
  const fl = new FilterList(raw, f.id);
  const converted = fl.getContent();
  stats.conversionErrors += fl.getConversionErrors().length;
  const lines = converted.split(/\r?\n/);
  let parsed = 0, dups = 0;
  const emittedBefore = net.length + cosmetic.length + scriptletRules.length;
  for (const line of lines) {
    const s = line.trim();
    if (!s || s.startsWith('!') || s.startsWith('# ') || s.startsWith('[')) continue;
    stats.inputLines++;
    if (seenText.has(s)) { stats.duplicateRules++; dups++; continue; }
    seenText.add(s);
    try {
      const r = RuleFactory.createRule(s, f.id);
      if (!r) continue;
      if (r instanceof NetworkRule) { handleNetwork(r, f.id); parsed++; }
      else if (r instanceof CosmeticRule) { handleCosmetic(r, f.id); parsed++; }
      else stats.skipped++;
    } catch { stats.skipped++; }
  }
  stats.parsed += parsed;
  const emitted = (net.length + cosmetic.length + scriptletRules.length) - emittedBefore;
  const header = {};
  for (const m of raw.matchAll(/^!\s*(Title|Homepage|Version|License|Expires)\s*:\s*(.+)$/gim)) {
    if (!(m[1] in header)) header[m[1]] = m[2].trim();
  }
  manifestFilters.push({
    id: f.id, name: f.name, file: f.file, sha256: sha256(raw), bytes: raw.length,
    parsed, emitted, duplicates: dups, defaultEnabled: f.on !== false,
    title: header.Title || f.name, homepage: header.Homepage || '',
    version: header.Version || '', license: header.License || '',
  });
  console.error(`${f.name}: parsed=${parsed} emitted=${emitted} duplicates=${dups} lines=${lines.length}`);
}

// Apply $badfilter by normalized rule text.
function normalize(t) {
  return t.replace(/\$badfilter,?/g, '$').replace(/,\$/g, '$').replace(/\$$/, '').trim();
}
const before = net.length;
const filteredNet = net.filter((r) => !badfilters.has(normalize(r.t)));
stats.badfilterRemoved = before - filteredNet.length;
stats.duplicateRules = stats.duplicateRules || 0;

// Build a self-contained scriptlet dispatcher from AdGuard's library. Each
// function is emitted as source; the app never evals remote code.
const lib = [];
const missing = [];
for (const name of [...scriptletNames].sort()) {
  try {
    const resolved = name === 'ubo-fingerprint2' ? 'fingerprintjs2' : name;
    const fn = scriptlets.getScriptletFunction(resolved);
    if (typeof fn !== 'function') { missing.push(name); continue; }
    lib.push(`${JSON.stringify(name)}: ${fn.toString()}`);
  } catch { missing.push(name); }
}
const dispatcher = `// Generated from @adguard/scriptlets ${SCRIPTLETS_VERSION} (GPL-3.0).
(function () {
  'use strict';
  if (window.__cwScriptlets) return;
  var fns = {
${lib.join(',\n')}
  };
  window.__cwScriptlets = fns;
  window.__cwRunScriptlet = function (name, args) {
    var fn = fns[name];
    if (typeof fn !== 'function') return false;
    try {
      fn({ name: name, args: args || [], engine: 'extension', version: ${JSON.stringify(SCRIPTLETS_VERSION)}, verbose: false }, args || []);
      return true;
    } catch (e) { return false; }
  };
})();
`;
fs.writeFileSync(path.join(out, 'scriptlets-lib.js'), dispatcher);

// PopupBlocker upstream metadata exclusions (kept to avoid known breakage).
const pb = fs.readFileSync(path.join(root, 'app/src/main/assets/popupblocker.user.js'), 'utf8');
const excludes = [];
for (const m of pb.matchAll(/^\/\/ @exclude\s+(.+)$/gm)) {
  const u = m[1].trim();
  try {
    const url = new URL(u.replace(/^\*:\/\//, 'https://'));
    excludes.push(url.hostname.replace(/^\*\./, ''));
  } catch { /* ignore */ }
}
fs.writeFileSync(path.join(out, 'popup-excludes.json'), JSON.stringify([...new Set(excludes)]));

fs.writeFileSync(path.join(out, 'network.json'), JSON.stringify(filteredNet));
fs.writeFileSync(path.join(out, 'cosmetic.json'), JSON.stringify(cosmetic));
fs.writeFileSync(path.join(out, 'scriptlets.json'), JSON.stringify(scriptletRules));
const manifest = {
  generatedAt: new Date().toISOString(),
  engine: '@adguard/tsurlfilter',
  scriptlets: SCRIPTLETS_VERSION,
  filters: manifestFilters,
  counts: { network: filteredNet.length, cosmetic: cosmetic.length, scriptlets: scriptletRules.length, scriptletFunctions: lib.length },
  stats,
  droppedByOption,
  missingScriptlets: missing,
};
fs.writeFileSync(path.join(out, 'manifest.json'), JSON.stringify(manifest, null, 2));
console.error(JSON.stringify({ counts: manifest.counts, stats, missingScriptlets: missing.length }, null, 2));
if (missing.length) console.error('Missing scriptlets:', missing.join(', '));
