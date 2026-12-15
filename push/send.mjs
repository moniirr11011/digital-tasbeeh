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
const to = now + 5 * 60000;                                             // the timer fires every 10 min: each alert lands within ~5 min of its time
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
function atHM(dayMs, tz, h, m) { const p = localParts(dayMs, tz), off = offsetMin(dayMs, tz); return Date.UTC(p.year, p.month - 1, p.day, h, m) - off * 60000; }
const at9 = (dayMs, tz) => atHM(dayMs, tz, 9, 0);
function localDayNo(ms, tz) { const p = localParts(ms, tz), off = offsetMin(ms, tz); return Math.floor((Date.UTC(p.year, p.month - 1, p.day) - off * 60000) / 864e5); }
// Ayah of the day — same pick as the app's home card (index.html dailyAyah)
const QURAN = JSON.parse(fs.readFileSync('quran.json', 'utf8'));
const QSTART = []; { let c = 0; for (const q of QURAN) { QSTART.push(c); c += q[4].length; } }
const TRC = {};
function ayahFor(n, lang) { let g = (n * 2654435761) % 6236; if (g < 0) g += 6236; let s = 1; while (s < 114 && g >= QSTART[s]) s++; const a = g - QSTART[s - 1] + 1;
  const tr = lang === 'bn' ? 'zhoque' : 'kanz'; const k = tr + s; if (!TRC[k]) { try { TRC[k] = JSON.parse(fs.readFileSync(`tr/${tr}/${s}.json`, 'utf8')); } catch (e) { TRC[k] = []; } }
  return { s, a, name: QURAN[s - 1][1], t: TRC[k][a - 1] || '' }; }
// occasional reminders (every 3rd day at 4:30 PM local) and Jumu'ah (Friday 11:00 AM local)
const NUDGE = [
  ['📿', 'কয়েক মিনিট যিকির করবেন?', 'A few minutes of dhikr?', 'তাসবিহ খুলে সুবহানাল্লাহ, আলহামদুলিল্লাহ, আল্লাহু আকবার পড়ুন', 'Open the tasbih and say SubhanAllah, Alhamdulillah, Allahu Akbar', 'tasbih'],
  ['📖', 'আজ কুরআনের কয়েকটি আয়াত', 'A few ayat of the Quran today', 'যেখানে থেমেছিলেন সেখান থেকে পড়ুন', 'Pick up where you left off', 'quran'],
  ['🤲', 'দোয়া ও যিকির', 'Dua and dhikr', 'সকাল-সন্ধ্যার আযকার একবার দেখে নিন', 'Take a moment for your daily adhkar', 'adhkar'],
  ['✨', 'আল্লাহর ৯৯ নাম', 'The 99 Names of Allah', 'আজ একটি নাম ও তার অর্থ জেনে নিন', 'Learn one Name and its meaning today', 'names'],
  ['🕌', 'আজকের নামাজের হিসাব', 'Today’s prayers', 'যে ওয়াক্তগুলো পড়েছেন, টিক দিয়ে রাখুন', 'Tick the prayers you have prayed', 'namaz'],
  ['🏛️', 'ইসলামের ৫টি স্তম্ভ', 'The 5 Pillars of Islam', 'কুরআন ও সহিহ হাদিস থেকে সংক্ষেপে', 'In brief, from the Quran and sahih hadith', 'pillars']];

const RMH = JSON.parse(fs.readFileSync('push/rmh.json', 'utf8'));   // one sahih hadith per prayer (same ones the app shows)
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
          body: (lang === 'bn' ? 'আযানের সময় — নামাজের সময় হয়েছে' : tx(lang, 'Adhan time — it’s time to pray')) + (city ? ` — ${city}` : '') }]);
      }
    }
  }
  // 10 minutes before each prayer: a short reminder with a sahih hadith on that prayer
  if (s.pre ?? s.pray) {
    for (const [k, m] of s.sch || []) {
      const ms = m * 60000 - 10 * 60000, h = RMH[k];
      if (h && ms > from && ms > now - 8 * 60000 && ms <= to) {
        const name = lang === 'bn' ? BN[k] : tx(lang, EN[k]); let txt = lang === 'bn' ? h.b : h.e; if (txt.length > 210) txt = txt.slice(0, 207) + '…';
        jobs.push([id, s, { kind: 'pre', open: 'namaz', tag: 'pre', title: '⏰ ' + (lang === 'bn' ? `${name} — আর ১০ মিনিট · ${hm(m * 60000, tz, lang)}` : `${name} in 10 minutes · ${hm(m * 60000, tz, lang)}`),
          body: `${txt} — ${lang === 'bn' ? h.rb : h.re}` }]);
      }
    }
  }
  // 20 minutes after each prayer time: a gentle check. The phone itself decides which wording to show
  // (it knows whether the prayer is ticked; that never leaves the phone).
  if (s.chk ?? s.pray) {
    for (const [k, m] of s.sch || []) {
      const ms = m * 60000 + 20 * 60000;
      if (ms > from && ms > now - 15 * 60000 && ms <= to) {
        const name = lang === 'bn' ? BN[k] : tx(lang, EN[k]);
        jobs.push([id, s, { kind: 'chk', p: k === 'jumuah' ? 'dhuhr' : k, open: 'namaz', tag: 'chk',
          title: lang === 'bn' ? `🤲 ${name}${name.endsWith('া') ? 'র' : 'ের'} নামাজ পড়েছেন?` : `🤲 Have you prayed ${name}?`,
          body: lang === 'bn' ? 'পড়ে থাকলে আল্লাহ কবুল করুন — অ্যাপে টিক দিন। না পড়লে এখনো সময় আছে, এখনই পড়ে নিন।' : 'If you have, may Allah accept it — tick it in the app. If not, there is still time: pray now.',
          t2: lang === 'bn' ? `✓ ${name} আদায় হয়েছে` : `✓ ${name} prayed`, b2: lang === 'bn' ? 'আল্লাহ কবুল করুন।' : 'May Allah accept it.' }]);
      }
    }
  }
  // every evening at 9: open the Quran
  if (s.qr ?? s.ng) {
    for (const dms of [from, to]) {
      const t = atHM(dms, tz, 21, 0);
      if (t > from && t > now - 3600000 && t <= to && !jobs.some(j => j[0] === id && j[2].kind === 'quran'))
        jobs.push([id, s, { kind: 'quran', open: 'quran', tag: 'quran', title: lang === 'bn' ? '📖 আজ কুরআন পড়েছেন?' : '📖 Time for the Quran',
          body: lang === 'bn' ? 'কয়েকটি আয়াত হলেও পড়ুন — যেখানে থেমেছিলেন সেখান থেকে শুরু করুন' : 'Read even a few ayat today — pick up where you left off' }]);
    }
  }
  if (s.pray) {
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
  if (s.ay) {
    for (const dms of [from, to]) {
      const t = atHM(dms, tz, 19, 30);
      if (t > from && t > now - 3 * 3600000 && t <= to && !jobs.some(j => j[0] === id && j[2].kind === 'ayah')) {
        const A = ayahFor(localDayNo(t, tz), lang); let txt = A.t; if (txt.length > 200) txt = txt.slice(0, 197) + '…';
        const ref = (lang === 'bn' ? 'সূরা ' : 'Surah ') + A.name + ' ' + (lang === 'bn' ? bnDig(A.s + ':' + A.a) : A.s + ':' + A.a);
        jobs.push([id, s, { kind: 'ayah', open: 'home', tag: 'ayah', title: '📖 ' + (lang === 'bn' ? 'আজকের আয়াত' : tx(lang, 'Ayah of the day')), body: txt ? `${txt} — ${ref}` : ref }]);
      }
    }
  }
  if (s.ng) {
    for (const dms of [from, to]) {
      const dn = localDayNo(dms, tz), p = localParts(dms, tz), wd = new Date(Date.UTC(p.year, p.month - 1, p.day)).getUTCDay();
      if (wd === 5) { const t = atHM(dms, tz, 11, 0);
        if (t > from && t > now - 3600000 && t <= to && !jobs.some(j => j[0] === id && j[2].kind === 'nudge'))
          jobs.push([id, s, { kind: 'nudge', open: 'namaz', tag: 'nudge', title: lang === 'bn' ? '🕌 আজ জুমার দিন' : '🕌 ' + tx(lang, 'It’s Friday — Jumu‘ah today'), body: lang === 'bn' ? 'জুমার নামাজের প্রস্তুতি নিন' : tx(lang, 'Get ready for the Jumu‘ah prayer') }]); }
      else if (dn % 3 === 0) { const t = atHM(dms, tz, 16, 30);
        if (t > from && t > now - 3600000 && t <= to && !jobs.some(j => j[0] === id && j[2].kind === 'nudge')) {
          const N = NUDGE[Math.floor(dn / 3) % NUDGE.length];
          jobs.push([id, s, { kind: 'nudge', open: N[5], tag: 'nudge', title: N[0] + ' ' + (lang === 'bn' ? N[1] : tx(lang, N[2])), body: lang === 'bn' ? N[3] : tx(lang, N[4]) }]); } }
    }
  }
}

const TEST = process.env.TEST === '1';   // manual run with "test" ticked: one test notification to every device, nothing else
const ONLY = (process.env.ONLY || '').trim();   // with TEST: send a plainly-labelled test to the one device whose id starts with this
if (TEST && ONLY) { jobs.length = 0;
  for (const [id, s] of Object.entries(cache.subs)) if (id.startsWith(ONLY) && s && s.s && s.s.endpoint)
    jobs.push([id, s, { kind: 'test', open: 'home', tag: 'test' + ONLY, title: '🕌 Ibadah 360 — test ' + ONLY.slice(0, 2).toUpperCase(), body: 'Test notification ' + ONLY.slice(0, 2).toUpperCase() + ' · ' + new Date(now).toISOString().slice(11, 16) + ' UTC' }]);
} else if (TEST) { jobs.length = 0;
  for (const [id, s] of Object.entries(cache.subs)) { if (!s || !s.s || !s.s.endpoint) continue; const bn = (s.lang || 'en') === 'bn';
    const tz = s.tz || 'UTC', lang = s.lang || 'en', A = ayahFor(localDayNo(now, tz), lang); let txt = A.t; if (txt.length > 200) txt = txt.slice(0, 197) + '…';
    const ref = (bn ? 'সূরা ' : 'Surah ') + A.name + ' ' + (bn ? bnDig(A.s + ':' + A.a) : A.s + ':' + A.a);
    jobs.push([id, s, { kind: 'ayah', open: 'home', tag: 'ayah', title: '📖 ' + (bn ? 'আজকের আয়াত' : tx(lang, 'Ayah of the day')), body: txt ? `${txt} — ${ref}` : ref }]); } }
for (const [id, s, m] of jobs) console.log('job', id.slice(0, 6), m.kind, s.city || '', s.lang || '');
let ok = 0, gone = 0, fail = 0;
for (let i = 0; i < jobs.length; i += 50) {
  await Promise.all(jobs.slice(i, i + 50).map(async ([id, s, msg]) => {
    if (DRY) { console.log('WOULD SEND', id.slice(0, 8), JSON.stringify(msg)); ok++; return; }
    try { await webpush.sendNotification(s.s, JSON.stringify(msg), { TTL: ['hadith', 'ayah', 'nudge'].includes(msg.kind) ? 6 * 3600 : 1800, urgency: ['hadith', 'ayah', 'nudge'].includes(msg.kind) ? 'normal' : 'high' }); ok++; }
    catch (e) {
      if (e.statusCode === 404 || e.statusCode === 410) { gone++; delete cache.subs[id]; await db.doc('push/' + id).delete().catch(() => {}); }
      else { fail++; console.log('send error', e.statusCode || '', String(e.body || e.message).slice(0, 120)); }
    }
  }));
}
await metaRef.set({ ...(TEST ? {} : { to }), ranAt: now, subs: Object.keys(cache.subs).length, sent: ok }, { merge: true });
fs.mkdirSync('push/.cache', { recursive: true });
fs.writeFileSync(CACHE, JSON.stringify(cache));
console.log(`window ${new Date(from).toISOString()} → ${new Date(to).toISOString()} · subscribers ${Object.keys(cache.subs).length} · sent ${ok} · expired ${gone} · failed ${fail}`);
