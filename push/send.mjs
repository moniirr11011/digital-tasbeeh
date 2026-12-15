// Ibadah 360 — sends prayer-time and hadith-of-the-day notifications.
// Runs on GitHub Actions every ~10 minutes. Each phone uploads only: a push address, time zone,
// language, city name and its next 30 days of prayer times (computed on the phone). No location.
import fs from 'node:fs';
import admin from 'firebase-admin';
import webpush from 'web-push';

const PUB = 'BO442xqh30OZ64aMpwxa9NuWUSZ_Uul-Yg8JHLO5rAtbCNixevdqslY61OIUUjjmuxNOz81IspCDWs00LzWjMH8';
const SA = JSON.parse(process.env.FIREBASE_SA || '{}');
const DRY = process.env.DRY === '1';   // local test: no Firestore, no sending
if (!DRY && (!SA.project_id || !process.env.VAPID_PRIVATE)) { console.log('Secrets missing — nothing sent.'); process.exit(0); }
let db;
if (!DRY) { webpush.setVapidDetails('https://moniirr11011.github.io/digital-tasbeeh/', PUB, process.env.VAPID_PRIVATE); admin.initializeApp({ credential: admin.credential.cert(SA) }); db = admin.firestore(); }
else db = { doc: () => ({ get: async () => ({ data: () => ({ to: +process.env.DRY_FROM }) }), set: async () => {}, delete: async () => {} }), collection: () => ({ where: () => ({ get: async () => ({ forEach: () => {} }) }) }) };
const CACHE = 'push/.cache/subs.json';

const now = +process.env.DRY_NOW || Date.now();
const metaRef = db.doc('pushmeta/state');
const meta = (await metaRef.get()).data() || {};
let from = Math.max(meta.to || now - 15 * 60000, now - 3 * 3600000);   // never replay more than 3 h
const to = now + 12 * 60000;                                            // a little ahead: runs can be late
if (to <= from) { console.log('window empty'); process.exit(0); }

// subscriptions: local cache + only the documents changed since the last run (keeps Firestore reads tiny)
let cache = { u: 0, subs: {} };
try { cache = JSON.parse(fs.readFileSync(CACHE, 'utf8')); } catch (e) {}
const full = !cache.u || new Date(now).getUTCHours() === 0 && new Date(now).getUTCMinutes() < 10;
if (full) cache.subs = {};
const snap = await db.collection('push').where('u', '>', full ? 0 : cache.u - 60000).get();
snap.forEach(d => { const x = d.data(); try { cache.subs[d.id] = JSON.parse(x.j); cache.subs[d.id]._u = x.u; } catch (e) {} });
cache.u = now;

// texts
const LANG = {};
const tx = (lang, en) => { if (!LANG[lang]) { try { LANG[lang] = JSON.parse(fs.readFileSync(`lang/${lang}.json`, 'utf8')); } catch (e) { LANG[lang] = {}; } } return LANG[lang][en] || en; };
const BN = { fajr: 'ফজর', dhuhr: 'যোহর', asr: 'আসর', maghrib: 'মাগরিব', isha: 'এশা', jumuah: 'জুমা' };
const EN = { fajr: 'Fajr', dhuhr: 'Dhuhr', asr: 'Asr', maghrib: 'Maghrib', isha: 'Isha', jumuah: 'Jumu‘ah' };
const bnDig = s => String(s).replace(/\d/g, d => '০১২৩৪৫৬৭৮৯'[d]);
const hm = (ms, tz, lang) => { const t = new Intl.DateTimeFormat('en-US', { timeZone: tz, hour: 'numeric', minute: '2-digit' }).format(new Date(ms)); return lang === 'bn' ? bnDig(t) : t; };
const HADITH = JSON.parse(fs.readFileSync('hadith.json', 'utf8'));
// same pick as the app's home card: day number of the local midnight
function localParts(ms, tz) { const o = {}; for (const p of new Intl.DateTimeFormat('en-US', { timeZone: tz, hourCycle: 'h23', year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric' }).formatToParts(new Date(ms))) o[p.type] = +p.value; return o; }
function offsetMin(ms, tz) { const p = localParts(ms, tz); return Math.round((Date.UTC(p.year, p.month - 1, p.day, p.hour % 24, p.minute) - Math.floor(ms / 60000) * 60000) / 60000); }
function hadithFor(ms, tz) { const p = localParts(ms, tz), off = offsetMin(ms, tz); const mid = Date.UTC(p.year, p.month - 1, p.day) - off * 60000; return HADITH[hdPick(Math.floor(mid / 864e5), HADITH.length)]; }
// same rule as the app (index.html hdPick)
function hdPick(n, len) { const g = (a, b) => b ? g(b, a % b) : a; let k = 113; while (g(k, len) !== 1) k++; return ((n * k) % len + len) % len; }
function at9(dayMs, tz) { const p = localParts(dayMs, tz), off = offsetMin(dayMs, tz); return Date.UTC(p.year, p.month - 1, p.day, 9, 0) - off * 60000; }

const jobs = [];
for (const [id, s] of Object.entries(cache.subs)) {
  if (!s || !s.s || !s.s.endpoint) continue;
  const lang = s.lang || 'en', tz = s.tz || 'UTC', city = lang === 'bn' ? (s.cityBn || s.city) : s.city;
  // morning / evening adhkar reminders: 20 min after Fajr, 15 min after Asr (taken from the same uploaded schedule)
  if (s.adm || s.ade) {
    for (const [k, m] of s.sch || []) {
      const isM = s.adm && k === 'fajr', isE = s.ade && k === 'asr';
      if (!isM && !isE) continue;
      const ms = m * 60000 + (isM ? 20 : 15) * 60000;
      if (ms > from && ms > now - 20 * 60000 && ms <= to) jobs.push([id, s, { kind: isM ? 'adm' : 'ade', open: 'adhkar', tag: isM ? 'adm' : 'ade',
        title: isM ? (lang === 'bn' ? '🌅 সকালের আযকার' : '🌅 ' + tx(lang, 'Morning adhkar')) : (lang === 'bn' ? '🌇 সন্ধ্যার আযকার' : '🌇 ' + tx(lang, 'Evening adhkar')),
        body: lang === 'bn' ? 'আযকার পড়ার সময় — অ্যাপ খুলে শুরু করুন' : tx(lang, 'Time for your adhkar — open the app to begin') }]);
    }
  }
  if (s.pray) {
    for (const [k, m] of s.sch || []) {
      const ms = m * 60000;
      if (ms > from && ms > now - 20 * 60000 && ms <= to) {
        const name = lang === 'bn' ? BN[k] : tx(lang, EN[k]);
        jobs.push([id, s, { kind: k, open: 'namaz', tag: 'pray', title: `🕌 ${name} · ${hm(ms, tz, lang)}`,
          body: (lang === 'bn' ? 'নামাজের সময় হয়েছে' : tx(lang, 'It’s time to pray')) + (city ? ` — ${city}` : '') }]);
      }
    }
    // the uploaded schedule is about to run out (app not opened for ~4 weeks): one gentle nudge
    const last = (s.sch || []).reduce((a, x) => Math.max(a, x[1] * 60000), 0);
    if (last && last - 864e5 > from && last - 864e5 <= to)
      jobs.push([id, s, { kind: 'refresh', open: 'home', tag: 'refresh', title: '🕌 Ibadah 360',
        body: lang === 'bn' ? 'নামাজের নোটিফিকেশন চালু রাখতে একবার অ্যাপটি খুলুন' : 'Open the app once to keep prayer notifications coming' }]);
  }
  if (s.had) {
    for (const dms of [from, to]) {
      const t9 = at9(dms, tz);
      if (t9 > from && t9 <= to && !jobs.some(j => j[0] === id && j[2].kind === 'hadith')) {
        const h = hadithFor(t9 + 3600000, tz), ref = (h.c === 'bukhari' ? (lang === 'bn' ? 'সহিহ বুখারি ' : 'Sahih al-Bukhari ') : (lang === 'bn' ? 'সহিহ মুসলিম ' : 'Sahih Muslim ')) + (lang === 'bn' ? bnDig(h.n) : h.n);
        let txt = lang === 'bn' ? h.b : h.e.replace(/\s*:\s*/, ': '); if (txt.length > 220) txt = txt.slice(0, 217) + '…';
        jobs.push([id, s, { kind: 'hadith', open: 'home', tag: 'hadith', title: '📜 ' + (lang === 'bn' ? 'আজকের হাদিস' : tx(lang, 'Hadith of the day')), body: `${txt} — ${ref}` }]);
      }
    }
  }
}

let ok = 0, gone = 0, fail = 0;
for (let i = 0; i < jobs.length; i += 50) {
  await Promise.all(jobs.slice(i, i + 50).map(async ([id, s, msg]) => {
    if (DRY) { console.log('WOULD SEND', id.slice(0, 8), JSON.stringify(msg)); ok++; return; }
    try { await webpush.sendNotification(s.s, JSON.stringify(msg), { TTL: msg.kind === 'hadith' ? 6 * 3600 : 1800, urgency: msg.kind === 'hadith' ? 'normal' : 'high' }); ok++; }
    catch (e) {
      if (e.statusCode === 404 || e.statusCode === 410) { gone++; delete cache.subs[id]; await db.doc('push/' + id).delete().catch(() => {}); }
      else { fail++; console.log('send error', e.statusCode || '', String(e.body || e.message).slice(0, 120)); }
    }
  }));
}
await metaRef.set({ to, ranAt: now, subs: Object.keys(cache.subs).length, sent: ok }, { merge: true });
fs.mkdirSync('push/.cache', { recursive: true });
fs.writeFileSync(CACHE, JSON.stringify(cache));
console.log(`window ${new Date(from).toISOString()} → ${new Date(to).toISOString()} · subscribers ${Object.keys(cache.subs).length} · sent ${ok} · expired ${gone} · failed ${fail}`);
