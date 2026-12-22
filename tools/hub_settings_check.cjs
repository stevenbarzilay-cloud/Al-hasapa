// Real-Chromium check of the hub's settings tab against a mock of the native bridge: editing every game's link, adding one game,
// adding several, deleting, and the diagnostics. Needs the `playwright` package.   node tools/hub_settings_check.cjs
const { chromium } = require('playwright');
const http = require('http'), fs = require('fs'), path = require('path');
const ROOT = path.join(__dirname, '..', 'app', 'src', 'main', 'assets');
const MIME = { '.html': 'text/html', '.js': 'text/javascript', '.json': 'application/json', '.webp': 'image/webp', '.ttf': 'font/ttf', '.woff2': 'font/woff2' };
let bad = 0;
const ok = (c, m) => { console.log((c ? 'ok   ' : 'FAIL ') + m); if (!c) bad++; };

const server = http.createServer((req, res) => {
  const f = path.join(ROOT, decodeURIComponent(req.url.split('?')[0]));
  if (!f.startsWith(ROOT) || !fs.existsSync(f) || fs.statSync(f).isDirectory()) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'content-type': MIME[path.extname(f)] || 'application/octet-stream' }); fs.createReadStream(f).pipe(res);
});

const MOCK = ({ catalog, diag }) => {
  let rev = 0, st = null; window.__calls = [];
  window.__st = () => JSON.parse(JSON.stringify(st));
  window.couchNative = {
    loadState() { return JSON.stringify({ rev, fresh: st === null, state: st }) },
    saveState(json, base) { if (Number(base) !== rev) return '-1'; st = JSON.parse(json); rev++; return String(rev) },
    migrateState(json) { if (st !== null) return '-1'; st = JSON.parse(json); rev++; return String(rev) },
    loadCatalog() { return catalog }, play(id) { window.__calls.push('play:' + id) }, openAccounts() { window.__calls.push('accounts') },
    exportBackup() { return '{}' }, copyText(t) { window.__calls.push('copy:' + t.length); return 'ok' }, importBackup() { return '{}' },
    diagnostics() { return diag },
  };
};

server.listen(0, '127.0.0.1', async () => {
  const port = server.address().port;
  const catalog = fs.readFileSync(path.join(ROOT, 'games.json'), 'utf8');
  const total = JSON.parse(catalog).games.length;
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ viewport: { width: 960, height: 540 }, locale: 'he-IL' });
  await ctx.addInitScript(MOCK, { catalog, diag: 'app 1.4.0 (release), android 9\n--- the last start ---\nactivity created: 900 ms\nhub ready: 5300 ms' });
  const page = await ctx.newPage(); const errs = []; page.on('pageerror', e => errs.push(String(e)));
  await page.goto(`http://127.0.0.1:${port}/hub/index.html?tv=1`); await page.waitForTimeout(700);

  ok(await page.evaluate(() => document.documentElement.classList.contains('tv') && document.documentElement.classList.contains('reduce-motion')), 'tv=1 puts the hub in its light mode (no recolouring layers, no animations)');
  ok(await page.evaluate(() => getComputedStyle(document.querySelector('.art .tint') || document.body).display === 'none' || !document.querySelector('.art .tint')), 'the illustration tint layers are not drawn on a TV');

  // Under the cushions: the suggestions we picked by hand come first, in their order, one at a time; "later" sends one to the back.
  const want = JSON.parse(catalog).games.filter(g => g.pick).sort((a, b) => a.pick - b.pick).map(g => g.id);
  const queued = await page.evaluate(() => queue().map(g => g.id));
  ok(want.length === 10 && JSON.stringify(queued.slice(0, 10)) === JSON.stringify(want), `the ten suggestions are offered first, in the order given (${queued.slice(0, 10).join(', ')})`);
  ok(queued.length === JSON.parse(catalog).games.filter(g => !g.lib).length && new Set(queued).size === queued.length, 'and every other suggestion follows, each once');
  await page.click('.tab[data-view="disc"]'); await page.waitForTimeout(200);
  ok(await page.evaluate(() => document.querySelector('#dcard').dataset.id === 'albumdle' && document.querySelector('#dcard').textContent.includes('מנחשים את האמן, האלבום ושנת היציאה לפי העטיפה.')), 'the first card under the cushions is Albumdle, with its sentence');

  // The "score" kind (1.9.7): more is better, out of its whole or against our best; the same numbers as the app's own (ResultsTest).
  const sc = await page.evaluate(() => {
    const day = TODAY();
    const pts = (id, text) => { const p = parseResult(text, "score"); return p ? resultPts(id, { ...p, kind: "score" }, day) : null; };
    return [pts("catfishing", "Catfishing #812 8/10 🐟"), pts("dialed", "Dialed Daily #120\n🎨 41.23/50"), pts("timeguessr", "TimeGuessr #498 34,567/50,000"), pts("catfishing", "0/10"),
      JSON.stringify(parseResult("Thrice #44: 13 points", "score")), parseResult("#812", "score"), fmtVal("score", { v: 8, max: 10, kind: "score" })];
  });
  ok(JSON.stringify(sc) === JSON.stringify([8, 8, 7, 1, '{"v":13,"fail":false}', null, '8/10']), `the hub counts "more is better" as the app does (${JSON.stringify(sc)})`);

  await page.click('.tab[data-view="settings"]'); await page.waitForTimeout(200);
  const rows = await page.evaluate(() => document.querySelectorAll('#ul .urlrow').length);
  ok(rows === total, `the settings tab lists every game's link (${rows} of ${total})`);
  // Since 1.9.10 every Haaretz game has a page of its own; a link set back to the main page by hand is still marked as one.
  const mainOnly = () => page.evaluate(() => [...document.querySelectorAll('#ul .urlrow')].filter(r => r.querySelector('.tag') && /עמוד ראשי/.test(r.textContent)).length);
  ok(await mainOnly() === 0, 'no Haaretz game leads only to the main page any more');
  await page.evaluate(() => { state.urls = state.urls || {}; state.urls.hzconn = 'https://www.haaretz.co.il/riddles'; renderSettings(); });
  ok(await mainOnly() === 1, 'a link set back to the main page is marked so');
  await page.evaluate(() => { delete state.urls.hzconn; renderSettings(); });
  ok(await page.evaluate(() => document.getElementById('diag').textContent.includes('hub ready: 5300 ms')), 'the diagnostics show what the app says about its last start');

  // 1) editing a link
  await page.fill('input[data-url="hzchain"]', 'https://www.haaretz.co.il/riddles/chain-today');
  await page.click('[data-act="saveLinks"]'); await page.waitForTimeout(200);
  let st = await page.evaluate(() => window.__st());
  ok(st.urls && st.urls.hzchain === 'https://www.haaretz.co.il/riddles/chain-today', 'a changed link is saved');
  await page.fill('input[data-url="hz5"]', 'http://not-secure.example/x');
  await page.click('[data-act="saveLinks"]'); await page.waitForTimeout(200);
  st = await page.evaluate(() => window.__st());
  ok(!st.urls.hz5 && st.urls.hzchain, 'a link that is not https is refused and nothing else is lost');
  ok(await page.evaluate(() => /https/.test(document.getElementById('toast').textContent)), 'and the person is told why');

  // 2) adding one game
  await page.fill('#ngName', 'Games of ours'); await page.fill('#ngUrl', 'https://games.example.org/daily');
  await page.selectOption('#ngMetric', 'time');
  await page.click('[data-act="addGame"]'); await page.waitForTimeout(250);
  st = await page.evaluate(() => window.__st());
  const c1 = (st.custom || [])[0];
  ok(c1 && c1.n === 'Games of ours' && c1.u === 'https://games.example.org/daily' && c1.metric === 'time' && c1.s === 'my', 'a new game is saved in the state as one of our own');
  ok(st.prefs[c1.id] === 'yes', 'and it goes straight onto the shelf');
  ok(await page.evaluate(id => !!document.querySelector(`#ul .urlrow[data-id="${id}"]`), c1.id), 'and has its own row in the list of links');
  await page.fill('#ngName', ''); await page.fill('#ngUrl', 'http://x');
  await page.click('[data-act="addGame"]'); await page.waitForTimeout(100);
  ok((await page.evaluate(() => window.__st())).custom.length === 1, 'a game with no name or no https link is not added');

  // 3) several at once
  await page.fill('#manyTxt', 'מילים בשש | https://a.example/1 | מילים\nמשחק שני | https://b.example/2\nשורה שבורה\nשלישי | http://insecure');
  await page.click('[data-act="addMany"]'); await page.waitForTimeout(250);
  st = await page.evaluate(() => window.__st());
  ok(st.custom.length === 3 && st.custom[1].k === 'מילים', 'a pasted list adds the lines that make sense (2 of 4)');
  ok(await page.evaluate(() => /2 משחקים/.test(document.getElementById('toast').textContent) && /2 שורות/.test(document.getElementById('toast').textContent)), 'and says how many it understood and how many it did not');

  // 4) our games are in the library and can be played
  await page.click('.tab[data-view="home"]'); await page.waitForTimeout(250);
  ok(await page.evaluate(id => !!document.querySelector(`.row[data-id="${id}"]`), c1.id), 'the new game shows in the evening list');
  await page.evaluate(id => playGame(id), c1.id);
  ok((await page.evaluate(() => window.__calls)).includes('play:' + c1.id), 'and pressing play asks the app to open it');

  // 5) deleting
  await page.click('.tab[data-view="settings"]'); await page.waitForTimeout(150);
  await page.click(`[data-act="delcustom"][data-id="${c1.id}"]`); await page.waitForTimeout(250);
  st = await page.evaluate(() => window.__st());
  ok(!st.custom.some(x => x.id === c1.id) && !st.prefs[c1.id], 'a game of ours can be removed again');
  ok(!(await page.evaluate(() => [...document.querySelectorAll('[data-act="delcustom"]')].some(b => !byId[b.dataset.id]))), 'only our own games offer deleting');
  ok(await page.evaluate(() => !document.querySelector('[data-act="delcustom"][data-id="wordle"]')), 'a built-in game cannot be deleted');

  await page.click('[data-act="copydiag"]'); await page.waitForTimeout(100);
  ok((await page.evaluate(() => window.__calls)).some(c => c.startsWith('copy:')), 'the diagnostics can be copied');
  ok(errs.length === 0, 'no JavaScript errors ' + errs.join('|'));
  // Each of us on our own phone, and the others (1.10): on a phone, in the app, the hub says who holds it (a user's mark beside their
  // piece) and offers a note; the others (someone who comes often, this evening's guest) can be the ones who cracked it.
  {
    const ctx2 = await browser.newContext({ viewport: { width: 400, height: 780 }, locale: 'he-IL' });
    await ctx2.addInitScript(MOCK, { catalog, diag: '' });
    await ctx2.addInitScript(() => {
      const add = () => Object.assign(window.couchNative, { me() { return 'b' }, openMe() { window.__calls.push('me') }, openNote() { window.__calls.push('note') }, notesWaiting() { return '2' } });
      if (window.couchNative) add(); else { let v; Object.defineProperty(window, 'couchNative', { configurable: true, get() { return v }, set(x) { v = x; add() } }) }
    });
    const p2 = await ctx2.newPage();
    const errs = []; p2.on('pageerror', e => errs.push(String(e)));
    await p2.goto(`http://127.0.0.1:${port}/hub/index.html`); await p2.waitForTimeout(700);
    const head = await p2.evaluate(() => ({ me: !document.getElementById('me').hidden, meText: document.getElementById('me').textContent, svgs: document.getElementById('me').querySelectorAll('svg').length, note: document.getElementById('noteBtn').textContent }));
    ok(head.me && head.svgs === 2, `who holds the phone shows, with a user's mark beside their piece (${JSON.stringify(head)})`);
    ok(head.note.includes('2'), 'the note button says two notes wait for the TV');
    await p2.click('#me'); await p2.click('#noteBtn');
    ok(JSON.stringify(await p2.evaluate(() => window.__calls.filter(c => c === 'me' || c === 'note'))) === '["me","note"]', 'both open the app\'s own dialogs');
    const crack = await p2.evaluate(() => {
      const t = TODAY();
      state.people = { u1a2b3c4: { name: 'דני', shape: 'star', color: 'green', at: 5 }, u5d6e7f8: { name: 'מיה', guest: true, day: EVENING(), color: 'mustard', at: 6 },
        u9a9a9a9: { name: 'אורחת של אתמול', guest: true, day: '2001-01-01', at: 7 }, ubbbbbbbb: { name: 'שהלך', removed: true, at: 8 } };
      const g = GAMES.find(x => x.id === 'wordle'); state.log[t] = state.log[t] || {}; state.log[t].wordle = { w: '', t: Date.now() }; save(); render();
      return [...document.querySelectorAll('[data-act="win"]')].filter(b => b.closest('.win') && b.closest('.win').getAttribute('aria-label').includes('Wordle')).map(b => b.dataset.w);
    });
    ok(JSON.stringify(crack) === '["a","b","u1a2b3c4","u5d6e7f8","t"]', `who cracked it: the two of us, the one who comes often, this evening's guest, together (${JSON.stringify(crack)})`);
    await p2.evaluate(() => { const b = [...document.querySelectorAll('[data-act="win"][data-w="u5d6e7f8"]')].find(x => x.closest('.win').getAttribute('aria-label').includes('Wordle')); b.click() });
    await p2.waitForTimeout(200);
    const after = await p2.evaluate(() => ({ w: state.log[TODAY()].wordle.w, toast: document.getElementById('toast').textContent }));
    ok(after.w === 'u5d6e7f8' && after.toast.includes('מיה'), `the guest is credited, and said so (${JSON.stringify(after)})`);
    await p2.click('.tab[data-view="stats"]'); await p2.waitForTimeout(200);
    ok(await p2.evaluate(() => document.querySelector('.crack').textContent.includes('מיה')), 'and counted among who cracked it');
    // 1.11.2: Haaretz's "מי אני?" counts its hints in steps, and the home reads them as the app does.
    const steps = await p2.evaluate(() => [parseResult('כל הכבוד! הצלחת לזהות את הדמות תוך 6 צעדים\n\nhttps://www.haaretz.co.il/riddles/x', 'hints'), parseResult('תוך צעד אחד', 'hints')]);
    ok(steps[0] && steps[0].v === 6 && steps[1] && steps[1].v === 1, `steps are read as hints (${JSON.stringify(steps)})`);
    // 1.11.2: the number set by hand wins over what was read and stays out of its whole; new text clears it again.
    const mend = await p2.evaluate(() => {
      openResult('dialed');
      const ta = document.getElementById('paste'), man = document.getElementById('man'), pv = () => document.getElementById('pv').textContent;
      const fire = el => el.dispatchEvent(new Event('input', { bubbles: true }));
      ta.value = '11/50'; fire(ta); const read = pv();
      man.value = '45'; fire(man); const byHand = pv();
      ta.value = '45.11/50'; fire(ta); const again = pv(), cleared = man.value;
      man.value = '44'; fire(man); document.getElementById('saveR').click();
      const pad = n => String(n).padStart(2, '0'), d = new Date(), k = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
      const r = state.log[k] && state.log[k].dialed && state.log[k].dialed.r;
      return { read, byHand, again, cleared, saved: r && { v: r.v, max: r.max, raw: r.raw } };
    });
    ok(mend.read.includes('11/50') && mend.byHand.includes('45/50') && mend.again.includes('45.11/50') && mend.cleared === '',
      `the home's sheet: read, mended by hand, read again (${JSON.stringify(mend)})`);
    ok(mend.saved && mend.saved.v === 44 && mend.saved.max === 50 && mend.saved.raw === '', `saved by the hand's number, out of 50, without the text (${JSON.stringify(mend.saved)})`);
    ok(errs.length === 0, 'no errors with the others (' + (errs.join(' | ') || 'none') + ')');
    await ctx2.close();
  }

  // 1.12: a save while the TV's changes arrived is kept and merged by the app ("~" before the revision): the page reads the state
  // again, quietly, and shows both its own change and what the TV brought, the same points.
  {
    const ctx3 = await browser.newContext({ viewport: { width: 400, height: 780 }, locale: 'he-IL' });
    await ctx3.addInitScript(({ catalog }) => {
      const pad = n => String(n).padStart(2, '0'), d = new Date(), day = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
      let rev = 3, st = { v: 1, names: { a: 'סטיב', b: 'רוני' }, prefs: {}, log: {} };
      window.__saves = [];
      window.couchNative = {
        loadState() { return JSON.stringify({ rev, fresh: false, state: st }) },
        // The app's side: the page's copy is kept, and what the TV brought meanwhile (a result of Bandle) is merged into it.
        saveState(json, base) { window.__saves.push(base); st = JSON.parse(json); st.log[day] = st.log[day] || {};
          st.log[day].bandle = { w: '', r: { v: 2, max: 6, fail: false, kind: 'guesses' }, t: Date.now() }; rev += 2; return '~' + rev },
        migrateState() { return '-1' }, loadCatalog() { return catalog }, play() {}, openAccounts() {}, exportBackup() { return '{}' }, copyText() { return 'ok' },
        importBackup() { return '{}' }, diagnostics() { return '' }, keyboardMode() { return 'yes' },
      };
    }, { catalog });
    const p3 = await ctx3.newPage();
    const errs3 = []; p3.on('pageerror', e => errs3.push(String(e)));
    await p3.goto(`http://127.0.0.1:${port}/hub/index.html`); await p3.waitForTimeout(700);
    await p3.click('.row[data-id="wordle"] [data-act="mark"]'); await p3.waitForTimeout(300);
    const merged = await p3.evaluate(() => ({ rows: ['wordle', 'bandle'].map(id => document.querySelector(`.row[data-id="${id}"]`).classList.contains('done')),
      rev: stateRev, toast: document.getElementById('toast').textContent, pts: document.querySelector('.cpts .cush text').textContent, saves: window.__saves }));
    ok(merged.rows[0] && merged.rows[1], `the page's own tick and the TV's result are both there (${JSON.stringify(merged.rows)})`);
    ok(merged.rev === 5 && !merged.toast.includes('התעדכנו'), `read again quietly, at the app's revision (${merged.rev}, "${merged.toast}")`);
    ok(/1[0-9]/.test(merged.pts), `the evening's points count both (${merged.pts})`);
    await p3.click('.row[data-id="connections"] [data-act="mark"]'); await p3.waitForTimeout(200);
    ok((await p3.evaluate(() => window.__saves)).join() === '3,5', 'and the next save is from the revision it read');
    // What arrives while something is being typed on the settings page waits for the page to be left.
    await p3.click('.tab[data-view="settings"]'); await p3.waitForTimeout(250);
    const typed = await p3.evaluate(() => { const f = document.getElementById('uf'); f.focus(); f.value = 'wor'; window.__reloadState();
      return { value: document.getElementById('uf').value, waits: reloadPending, focused: document.activeElement === document.getElementById('uf') }; });
    ok(typed.value === 'wor' && typed.waits && typed.focused, `the typing stays, the reading waits (${JSON.stringify(typed)})`);
    await p3.click('.tab[data-view="home"]'); await p3.waitForTimeout(200);
    ok(await p3.evaluate(() => reloadPending === false), 'and it is read when the page is left');
    ok(errs3.length === 0, 'no errors (' + (errs3.join(' | ') || 'none') + ')');
    await ctx3.close();
  }

  await browser.close(); server.close();
  console.log(bad ? `\n${bad} FAILED` : '\nall passed'); process.exit(bad ? 1 : 0);
});
