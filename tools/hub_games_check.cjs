// Real-Chromium check of the hub's games (2.1): the library's search (and what it finds beyond the shelf), its filters in two rows and
// our favourites (2.2), a game's own settings (how hard it is, how its result is read, its link), the points a level gives from the evening it was set on, LinkedIn's games kept off a TV,
// and a score in thousands read and shown with its commas. Needs `playwright`.
//   node tools/hub_games_check.cjs
const { chromium } = require('playwright');
const http = require('http'), fs = require('fs'), path = require('path');
const ROOT = path.join(__dirname, '..', 'app', 'src', 'main', 'assets');
const MIME = { '.html': 'text/html', '.json': 'application/json', '.webp': 'image/webp', '.woff2': 'font/woff2' };
let bad = 0;
const ok = (c, m) => { console.log((c ? 'ok   ' : 'FAIL ') + m); if (!c) bad++; };

const server = http.createServer((req, res) => {
  const f = path.join(ROOT, decodeURIComponent(req.url.split('?')[0]));
  if (!f.startsWith(ROOT) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'content-type': MIME[path.extname(f)] || 'application/octet-stream' }); fs.createReadStream(f).pipe(res);
});

const MOCK = ({ catalog }) => {
  let rev = 0, st = null; window.__calls = [];
  window.couchNative = {
    loadState() { return JSON.stringify({ rev, fresh: st === null, state: st }) },
    saveState(json, base) { if (Number(base) !== rev) return '-1'; st = JSON.parse(json); rev++; return String(rev) },
    migrateState(json) { if (st !== null) return '-1'; st = JSON.parse(json); rev++; return String(rev) },
    loadCatalog() { return catalog }, play(id) { window.__calls.push('play:' + id) }, openAccounts() {},
    exportBackup() { return '{}' }, copyText() { return 'ok' }, importBackup() { return '{}' }, diagnostics() { return '' },
    keyboardMode() { return '' }, openKeyboardMode() {},
  };
};

server.listen(0, '127.0.0.1', async () => {
  const port = server.address().port;
  const catalog = fs.readFileSync(path.join(ROOT, 'games.json'), 'utf8');
  const browser = await chromium.launch();
  const open = async (query = '') => {
    const ctx = await browser.newContext({ viewport: { width: 411, height: 914 }, locale: 'he-IL', deviceScaleFactor: 1 });
    await ctx.addInitScript(MOCK, { catalog });
    const page = await ctx.newPage(); const errs = []; page.on('pageerror', e => errs.push(String(e)));
    await page.goto(`http://127.0.0.1:${port}/hub/index.html${query}`); await page.waitForTimeout(700);
    return { page, errs, ctx };
  };
  const rows = (page) => page.evaluate(() => [...document.querySelectorAll('#libList .row')].map(r => r.dataset.id));

  // ---- the library's search ----
  {
    const { page, errs, ctx } = await open();
    const all = await rows(page);
    ok(all.length > 20 && all.includes('wordle') && all.includes('queens'), `the whole library before a search (${all.length})`);
    await page.click('#libq'); await page.keyboard.type('krill');
    let found = await rows(page);
    ok(found.join(',') === 'krillion,noillirk', 'a search for "krill" leaves Krillion and Noillirk (its words say it is Krillion\'s reverse): ' + found.join(','));
    ok(await page.evaluate(() => document.activeElement && document.activeElement.id === 'libq'), 'the field keeps the focus while typing');
    await page.fill('#libq', 'הקשר');
    found = await rows(page);
    ok(found.includes('hzconn'), 'a search in Hebrew finds Haaretz\'s "מה הקשר?": ' + found.join(','));
    await page.fill('#libq', 'waffle');
    found = await rows(page);
    const more = await page.evaluate(() => !!document.querySelector('#libList .more-found .row[data-id="waffle"]'));
    ok(found.includes('waffle') && more, 'beyond the shelf: Waffle, under "עוד במאגר"');
    await page.click('#libList .more-found .row[data-id="waffle"] [data-act="yes"]'); await page.waitForTimeout(150);
    ok(await page.evaluate(() => state.prefs.waffle === 'yes'), 'one press puts it on the shelf');
    await page.fill('#libq', 'zzzzqq');
    ok(await page.evaluate(() => document.querySelector('#libList .coda b').textContent.includes('לא מצאנו')), 'nothing found is said');
    await page.fill('#libq', '');
    ok((await rows(page)).length === all.length + 1, 'cleared: the whole library, Waffle in it');
    // 2.2: two rows of filters: the topics; then how we played a game and the sites (2.1.1). One of each, a second press lets it go.
    await page.fill('#libq', '');
    const chipRows = await page.evaluate(() => [...document.querySelectorAll('.lib-head .filters')].map(r => [...r.querySelectorAll('[data-filter]')].map(b => b.dataset.filter)));
    ok(chipRows.length === 2, 'two rows of filters');
    ok(chipRows[0].length > 4 && chipRows[0].every(v => !v.includes(':')) && chipRows[0].includes('היגיון'), 'the first: the topics (' + chipRows[0].join(',') + ')');
    ok(JSON.stringify(chipRows[1]) === JSON.stringify(['st:left', 'st:fav', 'st:old', 'site:nyt', 'site:hz', 'site:dl', 'site:lg']), 'the second: how we played, then the four sites: ' + chipRows[1].join(','));
    ok(!(await page.evaluate(() => [...document.querySelectorAll('.lib-head .f')].some(b => b.textContent.trim() === 'הכול'))), 'no "all" chip: nothing chosen is all');
    await page.click('.filters [data-filter="site:dl"]'); await page.waitForTimeout(100);
    found = await rows(page);
    ok(found.length === 7 && found.every(id => id.startsWith('dialed')), "Dialed: all of its seven games, and only them (" + found.join(',') + ')');
    await page.click('.filters [data-filter="site:lg"]'); await page.waitForTimeout(100);
    found = await rows(page);
    ok(JSON.stringify(found) === JSON.stringify(['moreless', 'wordless', 'songless', 'clueless', 'guessless']), 'More/Less games: its five, in Dialed\'s place (' + found.join(',') + ')');
    // The row stays where it was scrolled to when a chip in it is pressed (it is drawn again).
    const sl = await page.evaluate(() => { const r = document.querySelectorAll('.lib-head .filters')[1]; r.scrollLeft = -(r.scrollWidth - r.clientWidth); const before = r.scrollLeft;
      r.querySelector('[data-filter="site:lg"]').click(); return [before, document.querySelectorAll('.lib-head .filters')[1].scrollLeft]; });
    ok(sl[0] !== 0 && sl[0] === sl[1], 'the row stays where it was scrolled to: ' + sl.join(' → '));
    ok((await rows(page)).length === all.length + 1, 'pressed again: let go, the whole library');
    ok(await page.evaluate(() => [...document.querySelectorAll('.lib-head .f')].every(b => b.getAttribute('aria-pressed') === 'false')), 'and nothing is chosen');
    // How we played: not yet tonight, together with a site.
    await page.evaluate(() => { state.log[TODAY()] = { wordle: { w: '', t: 1 } }; save(); render(); });
    await page.click('.filters [data-filter="site:nyt"]'); await page.waitForTimeout(80);
    await page.click('.filters [data-filter="st:left"]'); await page.waitForTimeout(100);
    found = await rows(page);
    const sitesOf = ids => page.evaluate(ids => ids.map(id => byId[id].s + '/' + byId[id].k), ids);
    ok(found.length === 5 && !found.includes('wordle') && (await sitesOf(found)).every(x => x.startsWith('nyt/')), 'NYT\'s, not yet tonight: its other five (' + found.join(',') + ')');
    await page.click('.filters [data-filter="site:nyt"]'); await page.waitForTimeout(80);
    // Favourites: none yet says how to mark one; ♥ in a game's settings, and the filter has it.
    await page.click('.filters [data-filter="st:fav"]'); await page.waitForTimeout(100);
    ok((await rows(page)).length === 0 && await page.evaluate(() => document.querySelector('#libList .coda b').textContent.includes('עוד אין לנו מועדפים')), 'no favourites yet: it says how to mark one');
    await page.click('.filters [data-filter="st:fav"]'); await page.waitForTimeout(100);
    await page.click('.row[data-id="wordle"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => document.getElementById('cfgFav').getAttribute('aria-pressed') === 'false'), 'not a favourite until marked');
    await page.click('#cfgFav'); await page.click('#cfgSave'); await page.waitForTimeout(150);
    ok(await page.evaluate(() => state.favs && state.favs.wordle === true), 'marked: kept among our favourites');
    ok(await page.evaluate(() => !!document.querySelector('.row[data-id="wordle"] .nm .fav')), 'its row has a heart');
    await page.click('.filters [data-filter="st:fav"]'); await page.waitForTimeout(100);
    ok(JSON.stringify(await rows(page)) === JSON.stringify(['wordle']), 'favourites: Wordle alone');
    // A long time: two weeks or more since we last played it, together or alone, or never.
    await page.evaluate(() => { const k = key(daysAgo(20)), r = key(daysAgo(3)); state.log[k] = { connections: { w: '', t: 1 } }; state.log[r] = { strands: { w: '', t: 1 } };
      state.solo = { [r]: { mini: { a: { v: 1, max: 6, t: 1 } } } }; save(); render(); });
    await page.click('.filters [data-filter="st:old"]'); await page.waitForTimeout(100);
    found = await rows(page);
    ok(found.includes('connections') && found.includes('pips') && !found.includes('strands') && !found.includes('wordle') && !found.includes('mini'),
      'not for a long time: Connections (20 days) and Pips (never); not Strands (3 days), Wordle (tonight) or the Mini (alone, 3 days ago): ' + found.length);
    await page.click('.filters [data-filter="מילים"]'); await page.waitForTimeout(100);
    found = await rows(page);
    ok(found.includes('connections') && !found.includes('pips') && (await sitesOf(found)).every(x => x.endsWith('/מילים')), 'with a topic too: words, not for a long time (' + found.join(',') + ')');
    await page.click('.filters [data-filter="מילים"]'); await page.click('.filters [data-filter="st:old"]'); await page.waitForTimeout(100);
    ok((await rows(page)).length === all.length + 1, 'both let go: the whole library');
    // With a kind chosen, the search looks within it.
    await page.click('.filters [data-filter="היגיון"]'); await page.waitForTimeout(100);
    await page.fill('#libq', 'q');
    found = await rows(page);
    const kinds = await page.evaluate(ids => ids.map(id => byId[id].k), found);
    ok(found.length > 0 && kinds.every(k => k === 'היגיון'), 'a kind and a search together: only logic games that say "q" (' + found.join(',') + ')');
    ok(errs.length === 0, 'no JavaScript errors' + (errs.length ? ': ' + errs.join(' | ') : ''));
    await ctx.close();
  }

  // ---- a game's settings: difficulty, the kind of result, the link ----
  {
    const { page, errs, ctx } = await open();
    const t = await page.evaluate(() => TODAY());
    ok(await page.evaluate(() => !!document.querySelector('.row[data-id="hzlogic"] [data-act="gamecfg"]')), 'every row has its settings button');
    await page.click('.row[data-id="hzlogic"] [data-act="gamecfg"]'); await page.waitForTimeout(150);
    ok(await page.evaluate(() => document.getElementById('sheetTitle').textContent.includes('הגיונית')), 'the sheet is the game\'s');
    ok(await page.evaluate(() => document.querySelector('#sheet [data-lvl="1"]').getAttribute('aria-pressed') === 'true'), 'easy (×1) until set');
    await page.click('#sheet [data-lvl="3"]');
    await page.click('#cfgSave'); await page.waitForTimeout(150);
    const lv = await page.evaluate(() => state.levels.hzlogic);
    ok(JSON.stringify(lv) === JSON.stringify([[t, 3]]), 'hard from this evening: ' + JSON.stringify(lv));
    ok(await page.evaluate(() => document.querySelector('.row[data-id="hzlogic"] .lvl').textContent.includes('×2')), 'the row says how hard it is');
    // Played tonight: 2 for playing, twice. An evening before the level was set keeps what it had.
    await page.click('.row[data-id="hzlogic"] [data-act="mark"]'); await page.waitForTimeout(150);
    ok(await page.evaluate(t => entryPts('hzlogic', state.log[t].hzlogic, t), t) === 4, 'tonight it is worth twice as much');
    const before = await page.evaluate(t => { const y = '2026-01-01'; state.log[y] = { hzlogic: { w: '', t: 1 } }; return entryPts('hzlogic', state.log[y].hzlogic, y); }, t);
    ok(before === 2, 'an evening before it was set keeps its points');
    ok(await page.evaluate(() => levelOn('wordle', null)) === 1, 'other games are as they were');
    // Back to easy tonight: nothing left of it for tonight.
    await page.click('.row[data-id="hzlogic"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    await page.click('#sheet [data-lvl="1"]'); await page.click('#cfgSave'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => !state.levels.hzlogic), 'set back the same evening: nothing kept');
    // A medium level: 1.5, rounded as the app rounds.
    await page.evaluate(() => setLevel('wordle', 2));
    ok(await page.evaluate(t => { state.log[t] = state.log[t] || {}; state.log[t].wordle = { w: '', t: 2, r: { v: 4, max: 6, fail: false, kind: 'guesses' } }; return entryPts('wordle', state.log[t].wordle, t); }, t) === 11,
      'Wordle 4/6 at medium: (2 + 5) × 1.5 = 10.5, rounded to 11');
    // The kind of result: Noillirk's is ours, then the catalogue's again.
    await page.click('.row[data-id="noillirk"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => document.getElementById('cfgMetric').value) === 'score', 'Noillirk is read as a score');
    await page.selectOption('#cfgMetric', 'time'); await page.click('#cfgSave'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => state.metrics.noillirk === 'time' && metricOf(byId.noillirk) === 'time'), 'set to a time: kept, and used');
    await page.click('.row[data-id="noillirk"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    await page.selectOption('#cfgMetric', 'score'); await page.click('#cfgSave'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => !state.metrics.noillirk && metricOf(byId.noillirk) === 'score'), 'back to the catalogue\'s: nothing kept');
    // The link, from the same sheet.
    await page.click('.row[data-id="wordle"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    await page.fill('#cfgUrl', 'http://not-https.example'); await page.click('#cfgSave'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => !state.urls.wordle && document.getElementById('overlay').classList.contains('show')), 'a link that is not https is not taken');
    await page.fill('#cfgUrl', 'https://www.nytimes.com/games/wordle/index.html?x=1'); await page.click('#cfgSave'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => state.urls.wordle === 'https://www.nytimes.com/games/wordle/index.html?x=1' && byId.wordle.u === state.urls.wordle), 'our own link is kept');
    // A head-to-head game has no levels.
    await page.click('.row[data-id="queens"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => !document.querySelector('#sheet [data-lvl]')), 'LinkedIn\'s head-to-head games have no difficulty');
    await page.click('#sheet [data-act="close"]');
    // The settings page leads to each game's settings too.
    await page.evaluate(() => setView('settings')); await page.waitForTimeout(150);
    await page.click('#ul .urlrow[data-id="krillion"] [data-act="gamecfg"]'); await page.waitForTimeout(120);
    ok(await page.evaluate(() => document.getElementById('sheetTitle').textContent.includes('Krillion')), 'from the settings page as well');
    ok(errs.length === 0, 'no JavaScript errors' + (errs.length ? ': ' + errs.join(' | ') : ''));
    await ctx.close();
  }

  // ---- a score in thousands; LinkedIn's games kept off a TV ----
  {
    const { page, errs, ctx } = await open();
    const r = await page.evaluate(() => [parseResult('Noillirk #45 🎈🎈🎈\n4,350', 'score'), parseResult('Crowdict #1,045 · 12,345 🎈', 'score'), parseResult('Score: 6,780', 'score'),
      parseResult('Crowdict #1,045', 'score'), parseResult('Crowdict · November 30, 2026', 'score'), parseResult('Score: 41/50', 'score'), fmtVal('score', { v: 4350 }), fmtVal('score', { v: 41, max: 50 })]);
    ok(r[0] && r[0].v === 4350, 'Noillirk\'s 4,350 is read');
    ok(r[1] && r[1].v === 12345, 'the puzzle\'s number is not the score');
    ok(r[2] && r[2].v === 6780, 'a score said before its number');
    ok(r[3] === null && r[4] === null, 'a puzzle\'s number or a year alone is no score');
    ok(r[5] && r[5].max === 50, 'a fraction still wins');
    ok(r[6] === '4,350 נקודות' && r[7] === '41/50', 'shown with its commas: ' + r[6]);
    ok(errs.length === 0, 'no JavaScript errors' + (errs.length ? ': ' + errs.join(' | ') : ''));
    await ctx.close();
  }
  {
    const { page, errs, ctx } = await open('?tv=1');
    const ids = await page.evaluate(() => [...document.querySelectorAll('#libList .row')].map(r => r.dataset.id));
    ok(ids.length > 10 && !ids.some(id => ['queens', 'tango', 'zip', 'pinpoint', 'crossclimb', 'minisudoku', 'patches', 'wend'].includes(id)), 'on a TV, no LinkedIn game in the library');
    ok(await page.evaluate(() => !queue().some(g => g.s === 'li')), 'nor among the suggestions');
    ok(errs.length === 0, 'no JavaScript errors' + (errs.length ? ': ' + errs.join(' | ') : ''));
    await ctx.close();
  }

  await browser.close(); server.close();
  console.log(bad ? `\n${bad} FAILED` : '\nall passed');
  process.exit(bad ? 1 : 0);
});
