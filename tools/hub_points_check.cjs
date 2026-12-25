// Real-Chromium check of the evening's couch points on the phone's home (2.3): large, on a cushion of our colours in the illustration's
// row, with how they stand against our other evenings (a crown and a stamp when the record is broken). The arithmetic is held to the
// cases the app's own test uses (app/src/test/resources/standing_cases.json) and, on made-up histories, to dayPts itself.
// Needs `playwright`.
//   node tools/hub_points_check.cjs
const { chromium } = require('playwright');
const http = require('http'), fs = require('fs'), path = require('path');
const ROOT = path.join(__dirname, '..', 'app', 'src', 'main', 'assets');
const CASES = JSON.parse(fs.readFileSync(path.join(__dirname, '..', 'app', 'src', 'test', 'resources', 'standing_cases.json'), 'utf8')).cases;
const MIME = { '.html': 'text/html', '.json': 'application/json', '.webp': 'image/webp', '.woff2': 'font/woff2' };
let bad = 0;
const ok = (c, m) => { console.log((c ? 'ok   ' : 'FAIL ') + m); if (!c) bad++; };

const server = http.createServer((req, res) => {
  const f = path.join(ROOT, decodeURIComponent(req.url.split('?')[0]));
  if (!f.startsWith(ROOT) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'content-type': MIME[path.extname(f)] || 'application/octet-stream' }); fs.createReadStream(f).pipe(res);
});

const MOCK = ({ catalog, st0 }) => {
  let rev = 1, st = st0; window.__calls = [];
  window.couchNative = {
    loadState() { return JSON.stringify({ rev, fresh: false, state: st }) },
    saveState(json, base) { if (Number(base) !== rev) return '-1'; st = JSON.parse(json); rev++; return String(rev) },
    migrateState() { return '-1' }, loadCatalog() { return catalog }, play(id) { window.__calls.push('play:' + id) }, openAccounts() {},
    exportBackup() { return '{}' }, copyText() { return 'ok' }, importBackup() { return '{}' }, diagnostics() { return '' },
    keyboardMode() { return 'yes' }, openKeyboardMode() {},
  };
};

// The day in the browser is the day here (the same clock and zone).
const pad = n => String(n).padStart(2, '0');
const dayAgo = n => { const d = new Date(); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() - n); return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`; };
const IDS = ['wordle', 'connections', 'krillion', 'bandle', 'strands', 'timeguessr', 'hzconn', 'dialed'];
/** An evening worth [pts]: results of 2 + up to 10 each. */
const evening = pts => { const o = {}; let i = 0; while (pts >= 2) { const p = Math.min(12, pts); o[IDS[i++]] = { w: '', t: 1, ...(p > 2 ? { r: { v: p - 2, max: 10, fail: false, kind: 'score' } } : {}) }; pts -= p; } return o; };

server.listen(0, '127.0.0.1', async () => {
  const port = server.address().port;
  const catalog = fs.readFileSync(path.join(ROOT, 'games.json'), 'utf8');
  const browser = await chromium.launch();
  const open = async (log, size = { width: 411, height: 914 }, more = {}) => {
    const ctx = await browser.newContext({ viewport: size, locale: 'he-IL', deviceScaleFactor: 1 });
    await ctx.addInitScript(MOCK, { catalog, st0: { v: 1, names: { a: 'סטיב', b: 'רוני' }, prefs: {}, log, ...more } });
    const page = await ctx.newPage(); const errs = []; page.on('pageerror', e => errs.push(String(e)));
    await page.goto(`http://127.0.0.1:${port}/hub/index.html`); await page.waitForFunction(() => window.__ready !== false || document.querySelector('.cpts')); await page.waitForTimeout(250);
    return { page, errs, ctx };
  };

  // ---- the arithmetic: the cases the app is held to, and every evening's points at once against dayPts, on made-up histories ----
  {
    const { page, errs, ctx } = await open({});
    for (const c of CASES) {
      const got = await page.evaluate(c => { state.log = c.log; state.levels = c.levels || {}; const s = standing(c.day); return { points: s.pts, best: s.best, bestDay: s.bestDay || null, kind: s.kind, to: s.to }; }, c);
      const want = { ...c.want, to: c.want.to === undefined ? got.to : c.want.to };
      ok(JSON.stringify(got) === JSON.stringify(want), `${c.name}: ${c.want.kind}, ${c.want.points} against ${c.want.best}` + (JSON.stringify(got) === JSON.stringify(want) ? '' : ` — got ${JSON.stringify(got)}`));
    }
    const wrong = await page.evaluate(() => {
      let seed = 7; const rnd = n => (seed = (seed * 1103515245 + 12345) % 2147483648) % n; const out = [];
      for (let round = 0; round < 40; round++) {
        const log = {};
        for (let d = 0; d < 25; d++) { const k = key(daysAgo(rnd(60))); log[k] = log[k] || {};
          for (let g = 0; g < 6; g++) { const id = ['mini', 'noillirk', 'wordle', 'strands', 'queens', 'connections'][rnd(6)], q = rnd(7), v = 1 + rnd(12);
            log[k][id] = q === 0 ? { w: '', t: 1 } : q === 1 ? { d: { a: { v } } } : { w: '', r: q < 4 ? { v: v * 10, fail: rnd(6) === 0, kind: 'time' } : q === 4 ? { v: v * 500, fail: false, kind: 'score' } : q === 5 ? { v: Math.min(v, 6), max: 6, fail: false, kind: 'guesses' } : { v: Math.min(v, 10), max: 10, fail: false, kind: 'score' } }; } }
        state.log = log; state.levels = { mini: [[key(daysAgo(30)), 2]], noillirk: [[key(daysAgo(20)), 3]] };
        const all = allDayPts(); for (const k in log) if (all[k] !== dayPts(k)) out.push([round, k, all[k], dayPts(k)]);
      }
      return out;
    });
    ok(wrong.length === 0, 'every evening\'s points at once are dayPts\' own, on 40 made-up histories' + (wrong.length ? ': ' + JSON.stringify(wrong.slice(0, 4)) : ''));
    const ms = await page.evaluate(() => { const log = {}; for (let d = 0; d < 400; d++) { const o = {}; for (let g = 0; g < 30; g++) o[GAMES[g].id] = { w: '', r: { v: 60 + (d * g) % 90, fail: false, kind: 'time' } }; log[key(daysAgo(d))] = o; } state.log = log; const t = performance.now(); standing(TODAY()); return performance.now() - t; });
    ok(ms < 250, `400 full evenings are gone through in ${ms.toFixed(0)} ms`);
    ok(errs.length === 0, 'no JavaScript errors' + (errs.length ? ': ' + errs.join(' | ') : ''));
    await ctx.close();
  }

  // ---- how it looks: in the illustration's row, larger than any other number, whole at every width ----
  const look = page => page.evaluate(() => {
    const box = q => { const e = document.querySelector(q); if (!e) return null; const r = e.getBoundingClientRect(); return { l: r.left, r: r.right, t: r.top, b: r.bottom, w: r.width, h: r.height }; };
    const digits = document.querySelector('.cpts text').getBoundingClientRect();
    return { tag: box('.cpts'), cush: box('.cpts .cush'), ill: box('.duo .ill-couple'), digits: { h: digits.height, l: digits.left, r: digits.right }, count: parseFloat(getComputedStyle(document.querySelector('.count b')).fontSize),
      text: document.querySelector('.cpts text').textContent, words: document.querySelector('.cpts').innerText.replace(/\s+/g, ' ').trim(), said: document.querySelector('.cpts').getAttribute('aria-label'),
      crown: !!document.querySelector('.cpts .crown'), stamp: (document.querySelector('.cpts .stamp') || {}).textContent || '', fill: getComputedStyle(document.querySelectorAll('.cpts .cush > path')[1]).fill, trim: getComputedStyle(document.querySelector('.cpts .cush > path')).fill, w: innerWidth, sw: document.documentElement.scrollWidth };
  });
  const HISTORY = { [dayAgo(1)]: evening(36), [dayAgo(3)]: evening(58), [dayAgo(9)]: evening(24) };
  for (const size of [{ width: 360, height: 760 }, { width: 411, height: 914 }, { width: 914, height: 411 }, { width: 1280, height: 800 }]) {
    const { page, errs, ctx } = await open({ ...HISTORY, [dayAgo(0)]: evening(35) }, size); const m = await look(page), at = `${size.width}x${size.height}: `;
    ok(m.text === '35' && m.words.includes('עוד 24 לשיא חדש') && m.words.includes('58'), at + 'the points, and how far the record is: ' + m.words);
    ok(m.tag.t < m.ill.b && m.tag.b > m.ill.t && m.tag.l > m.ill.l, at + 'in the illustration\'s row, at its right');
    ok(m.tag.l >= m.ill.r - 24 && m.cush.r <= m.w + 1 && m.ill.l >= -1 && m.sw <= m.w, at + 'whole, and not over the two of us');
    ok(m.digits.h >= 1.4 * m.count && m.cush.h >= 90, at + `the largest number there (${m.digits.h.toFixed(0)} px a line, the games' count ${m.count.toFixed(0)} px)`);
    ok(m.cush.w / m.cush.h > .95 && m.cush.w / m.cush.h < 1.25, at + `nearly square, as the cushions on the TV's shelves (${m.cush.w.toFixed(0)} by ${m.cush.h.toFixed(0)})`);
    ok(m.digits.l > m.cush.l + 8 && m.digits.r < m.cush.r - 8, at + 'inside its cushion');
    ok(!m.crown && !m.stamp, at + 'no crown and no stamp before the record is broken');
    ok(errs.length === 0, at + 'no JavaScript errors' + (errs.length ? ': ' + errs.join(' | ') : ''));
    await ctx.close();
  }
  {
    const { page, ctx } = await open({ ...HISTORY, [dayAgo(0)]: evening(71) }); const m = await look(page);
    ok(m.crown && m.stamp === 'שיא חדש!' && m.words.includes('הקודם: 58'), 'the record broken: a crown, a stamp and the record before: ' + m.words);
    ok(m.said === '71 נקודות ספה הערב. שיא חדש. הקודם: 58', 'and said to a screen reader: ' + m.said);
    await page.click('.cpts'); await page.waitForTimeout(150);
    ok(await page.evaluate(() => view === 'stats' && /הערב הכי טוב שלנו: 71 נקודות/.test(document.getElementById('v-stats').innerText)), 'a press opens the numbers, with our best evening in them');
    await ctx.close();
  }
  {
    const { page, ctx } = await open({ ...HISTORY, [dayAgo(0)]: evening(58) }); const m = await look(page);
    ok(!m.crown && m.stamp === 'תיקו עם השיא!', 'as many as the record: a stamp, the crown waits for one more: ' + m.words);
    // One more game marked as played: the record is broken there and then, without opening the page again.
    await page.evaluate(() => { document.querySelector('.feat [data-act="mark"]').click(); }); await page.waitForTimeout(300);
    const n = await look(page);
    ok(n.text === '60' && n.crown && n.stamp === 'שיא חדש!', 'and one more game played breaks it at once: ' + n.words);
    const said = await page.evaluate(() => ({ toast: document.getElementById('toast').textContent, fresh: !!document.querySelector('.cpts.fresh'), moves: getComputedStyle(document.querySelector('.cpts .crown')).animationName }));
    ok(said.toast === 'שיא חדש לערב: 60!' && said.fresh && said.moves === 'crown', 'said in the message, and the crown comes down: ' + JSON.stringify(said));
    // One more after it: the crown is there, still, and the record is not announced again.
    await page.evaluate(() => { document.querySelector('.feat [data-act="mark"]').click(); }); await page.waitForTimeout(200);
    const again = await page.evaluate(() => ({ toast: document.getElementById('toast').textContent, fresh: !!document.querySelector('.cpts.fresh'), crown: !!document.querySelector('.cpts .crown') }));
    ok(again.crown && !again.fresh && !again.toast.includes('שיא'), 'announced once: ' + JSON.stringify(again));
    await ctx.close();
  }
  {
    // The record broken with a result from the sheet: its message says both.
    const { page, ctx } = await open({ ...HISTORY, [dayAgo(0)]: evening(48) });
    await page.evaluate(() => openResult('hz5')); await page.waitForTimeout(250);
    await page.fill('#man', '1'); await page.click('#saveR'); await page.waitForTimeout(250);
    const got = await page.evaluate(() => ({ toast: document.getElementById('toast').textContent, pts: document.querySelector('.cpts .cush text').textContent }));
    ok(got.pts === '60' && got.toast === 'נשמר. 12 נקודות ספה. שיא חדש לערב: 60!', 'a saved result that broke it: ' + JSON.stringify(got));
    await ctx.close();
  }
  {
    const { page, ctx } = await open({ [dayAgo(60)]: evening(83), ...{ [dayAgo(1)]: evening(36), [dayAgo(3)]: evening(24), [dayAgo(9)]: evening(24) }, [dayAgo(0)]: evening(47) }); const m = await look(page);
    ok(m.stamp === 'שיא החודש!' && !m.crown && m.words.includes('עוד 37 לשיא חדש'), 'the best of the month: its stamp, and how far the record still is: ' + m.words);
    await ctx.close();
  }
  {
    const { page, ctx } = await open({}); const m = await look(page);
    ok(m.text === '0' && m.words.includes('מחכות למשחק הראשון'), 'a new couch: nothing yet, said kindly: ' + m.words);
    await ctx.close();
  }
  {
    const { page, ctx } = await open({ ...HISTORY, [dayAgo(0)]: evening(35) }, undefined, { pieces: { a: { shape: 'star', color: 'teal' }, b: { shape: 'heart', color: 'mustard' } } }); const m = await look(page);
    ok(m.fill === 'rgb(56, 135, 142)' && m.trim === 'rgb(230, 181, 58)', `the cushion is in the first one's colour (teal), with a border in the second's (mustard): ${m.fill}, ${m.trim}`);
    await ctx.close();
  }
  {
    // Three digits and four still sit inside the cushion.
    const big = {}; const all = JSON.parse(catalog).games.filter(g => g.s !== 'li').slice(0, 45); all.forEach(g => { big[g.id] = { w: '', t: 1, r: { v: 10, max: 10, fail: false, kind: 'score' } }; });
    const { page, ctx } = await open({ ...HISTORY, [dayAgo(0)]: big }, undefined, { levels: Object.fromEntries(all.map(g => [g.id, [['2020-01-01', 3]]])) }); const m = await look(page);
    ok(+m.text > 999 && m.digits.l > m.cush.l + 4 && m.digits.r < m.cush.r - 4, `even ${m.text} points stay inside the cushion`);
    await ctx.close();
  }
  await browser.close(); server.close();
  console.log(bad ? `${bad} failed` : 'all passed'); process.exit(bad ? 1 : 0);
});
