// Real-Chromium check of what a TV does to lighten a page that paints its whole world on a canvas (LeanCanvas, Wonderhop):
//  - every canvas ends up with the pixels it would have had, over random drawings of every kind (native against ours). Opaque dots are
//    the same to the last bit; see-through ones may be one step apart, because the browser's own rounding of a blended picture depends
//    on how wide a piece of it is painted;
//  - what lies outside is skipped, empty layers too, tiny rectangles are put together, and all of that is counted;
//  - the pace: at most thirty pictures a second, also while the page is busy in the background, a rest after a heavy one, a press answered in between, and the page's own rules for
//    asking and taking back a picture hold;
//  - the page is told of fewer dots, its own lighter setting is asked for once, and only decorations stop.
// 1) ./gradlew :app:testTvDebugUnitTest --tests "app.couch.alhasapa.display.*"   (writes app/build/display-scripts/display-tv-wonderhop.js)
// 2) node tools/lean_check.cjs app/build/display-scripts [drawings] [from]        (needs the `playwright` package; no network)
const { chromium } = require('playwright');
const fs = require('fs');
const script = fs.readFileSync(process.argv[2] + '/display-tv-wonderhop.js', 'utf8');
const TAKE = fs.readFileSync(process.argv[2] + '/lean-take.js', 'utf8');
const PROGRAMS = +(process.argv[3] || 240), FROM = +(process.argv[4] || 1);
let bad = 0;
const ok = (c, m) => { console.log((c ? 'ok   ' : 'FAIL ') + m); if (!c) bad++; };

// One random drawing, the same for the same seed: every way a page can touch a canvas, in any order, with pauses in between.
const draw = async seed => {
  let a = seed * 2654435761 >>> 0; const rnd = () => { a = a + 0x6D2B79F5 | 0; let t = Math.imul(a ^ a >>> 15, 1 | a); t = t + Math.imul(t ^ t >>> 7, 61 | t) ^ t; return ((t ^ t >>> 14) >>> 0) / 4294967296; };
  const int = (lo, hi) => lo + Math.floor(rnd() * (hi - lo + 1)), pick = l => l[int(0, l.length - 1)], hex = n => n.toString(16).padStart(2, '0');
  const make = (w, h, o) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return { c, g: c.getContext('2d', o), depth: 0 }; };
  const L = [make(211, 157), make(211, 157), make(97, 61), make(130, 90, { alpha: false }), make(211, 157), make(120, 70)]; const reads = [], kept = window.__kept = [], marks = [];
  // The last canvas begins as a floor does: rows of dots, whole or with holes, a few see-through.
  { const l = L[5], d = l.g.createImageData(120, 70); for (let y = 0; y < 70; y++) { const w = int(40, 120), kind = pick([0, 0, 0, 1, 2]); for (let x = 0; x < w; x++) { const i = (y * 120 + x) * 4; if (kind === 1 && rnd() < .3) continue; for (let c = 0; c < 3; c++) d.data[i + c] = int(0, 255); d.data[i + 3] = kind === 2 && rnd() < .1 ? 120 : 255; } } l.g.putImageData(d, 0, 0); }
  // The pixels of a canvas now: kept here, and told by one number (fetched only when that differs).
  const mark = d => { const u = new Uint32Array(d.buffer); let k = 0x811c9dc5 | 0; for (let i = 0; i < u.length; i++) k = Math.imul(k ^ u[i], 16777619); kept.push(d); marks.push(k); };
  const plain = () => pick([() => '#' + hex(int(0, 255)) + hex(int(0, 255)) + hex(int(0, 255)), () => '#' + int(0, 15).toString(16) + int(0, 15).toString(16) + int(0, 15).toString(16),
    () => `rgb(${int(0, 255)},${int(0, 255)}, ${int(0, 255)})`])();
  const colour = () => pick([plain, plain, plain, () => `rgba(${int(0, 255)},${int(0, 255)},${int(0, 255)},${pick([1, .5, .2])})`, () => pick(['teal', 'WHITE', '#FFFFFF', '#fff', 'black', 'transparent', 'nonsense', 'hsl(200 50% 50%)'])])();
  const rough = pick([true, false]);   // half the drawings stay on whole dots, as pixel art does
  const at = (lo, hi) => rough && rnd() < .3 ? lo + rnd() * (hi - lo) : rnd() < .02 ? String(int(lo, hi)) : int(lo, hi);
  for (let step = 0, n = int(25, 60); step < n; step++) {
    const l = pick(L), g = l.g, W = l.c.width, H = l.c.height;
    switch (int(0, 30)) {
      case 28: case 29: case 30: { // a floor: one still picture copied row by row (or in small tiles), and at times painted on in the middle of it
        const s = rnd() < .7 ? L[5] : pick(L), m = pick([30, 70, 150, 260]), row = rnd() < .8, stop = rnd() < .25 ? int(1, m) : -1, x0 = int(-40, W), y0 = int(-30, H), w0 = int(8, 90);
        for (let i = 0; i < m; i++) { const w = row ? Math.min(w0 + i, s.c.width) : int(1, 20), h = row ? 1 : int(1, 14), sx = int(0, s.c.width - w), sy = row ? i % s.c.height : int(0, s.c.height - h);
          if (row || rnd() < .5) g.drawImage(s.c, sx, sy, w, h, x0 + (row ? int(-3, 3) : int(-30, 60)), y0 + (row ? i : int(-20, 60)), w, h); else g.drawImage(s.c, sx, sy, w, h, at(-20, W), at(-20, H), w, h);
          if (rnd() < .04) { g.fillStyle = plain(); g.fillRect(x0 + int(0, 30), y0 + int(0, 40), int(1, 9), 1); }
          if (i === stop) pick([() => { s.g.fillStyle = plain(); s.g.fillRect(3, 3, 30, 20); }, () => s.g.clearRect(5, 5, 20, 20), () => s.g.drawImage(L[2].c, 0, 0), () => { s.c.width = s.c.width; s.depth = 0; }, () => s.g.translate(1, 2)])(); }
        break; }
      case 0: case 1: case 2: { // a school of fish: many tiny rectangles near each other, some of them (or all) outside
        const cx = int(-60, W + 60), cy = int(-60, H + 60), r = int(4, 50), m = pick([12, 90, 430, 1300]), of = rnd() < .8 ? plain : colour; g.fillStyle = of();
        for (let i = 0; i < m; i++) { if (rnd() < .2) g.fillStyle = of(); g.fillRect(cx + int(-r, r), cy + int(-r, r), pick([1, 1, 1, 2, 3, 20]), pick([1, 1, 1, 2, 5])); } break; }
      case 3: case 4: g.fillStyle = colour(); g.fillRect(at(-40, W), at(-40, H), at(-20, 90), at(-20, 60)); break;
      case 5: { const gr = g.createLinearGradient(0, 0, W, H); gr.addColorStop(0, '#102030'); gr.addColorStop(1, '#f0e0a0'); g.fillStyle = gr; if (rnd() < .7) g.fillRect(int(0, W), int(0, H), int(1, 60), int(1, 40)); break; }
      case 6: { const p = g.createPattern(pick(L).c, 'repeat'); g.fillStyle = p; if (rnd() < .7) g.fillRect(int(-5, W), int(-5, H), int(1, 60), int(1, 40)); break; }
      case 7: g.globalAlpha = pick([1, 1, 1, .5, .25]); break;
      case 8: g.globalCompositeOperation = pick(['source-over', 'source-over', 'source-over', 'lighter', 'multiply', 'destination-out', 'source-atop', 'copy', 'xor', 'destination-over']); break;
      case 9: g.save(); l.depth++; break;
      case 10: case 11: g.restore(); l.depth = Math.max(0, l.depth - 1); break;
      case 12: case 13: g.translate(at(-30, 30), at(-30, 30)); break;
      case 14: pick([() => g.setTransform(1, 0, 0, 1, int(-9, 9), int(-9, 9)), () => g.resetTransform(), () => g.scale(pick([1, 2, .5]), pick([1, 2])), () => g.rotate(rough ? .2 : 0), () => g.transform(1, 0, 0, 1, 3, 4)])(); break;
      case 15: if (rnd() < .4) { g.beginPath(); g.rect(int(0, W), int(0, H), int(10, W), int(10, H)); g.clip(); } break;
      case 16: g.clearRect(-9999, -9999, 99999, 99999); break;
      case 17: g.clearRect(int(-10, W), int(-10, H), int(1, W), int(1, H)); break;
      case 18: case 19: case 20: { const s = pick(L); g.drawImage(s.c, at(-60, 60), at(-60, 60)); break; }
      case 21: { const s = pick(L); g.drawImage(s.c, at(-60, W), at(-60, H), pick([s.c.width, 40, 0]), pick([s.c.height, 30])); break; }
      case 22: { const s = pick(L), w = int(1, s.c.width), h = int(1, s.c.height), x = int(-5, s.c.width - w + 5), y = int(0, s.c.height - h); g.drawImage(s.c, x, y, w, h, at(-60, W), at(-60, H), pick([w, w, 25]), pick([h, h, 25])); break; }
      case 23: { // (No see-through dots into the canvas without transparency: the browser itself then holds nonsense, colours without a dot.)
        const d = g.createImageData(int(1, 40), int(1, 30)); for (let i = 0; i < d.data.length; i++) d.data[i] = i % 4 === 3 ? pick([255, 255, l === L[3] ? 255 : 0]) : int(0, 255); if (rnd() < .7) g.putImageData(d, int(-20, W), int(-20, H)); else g.putImageData(d, int(-20, W), int(-20, H), 2, 2, 9, 9); break; }
      case 24: pick([() => { g.beginPath(); g.arc(int(0, W), int(0, H), int(2, 30), 0, 7); g.fill(); }, () => { g.strokeStyle = colour(); g.strokeRect(int(0, W), int(0, H), int(1, 50), int(1, 50)); }, () => { g.beginPath(); g.moveTo(int(0, W), int(0, H)); g.lineTo(int(0, W), int(0, H)); g.stroke(); }, () => g.fillText('hop', int(0, W), int(0, H))])(); break;
      case 25: { mark(g.getImageData(0, 0, W, H).data); reads.push(g.fillStyle + '', g.globalAlpha, g.globalCompositeOperation); break; }
      case 26: pick([() => { if (rnd() < .3) { l.c.width = W; l.depth = 0; } }, () => { if (rnd() < .3) { l.c.setAttribute('height', H); l.depth = 0; } }, () => { if (rnd() < .25) { g.shadowColor = '#203040'; g.shadowBlur = pick([0, 3]); g.shadowOffsetX = 2; } }, () => { if (rnd() < .3 && g.reset) { g.reset(); l.depth = 0; } }, () => { l.c.toDataURL(); mark(g.getImageData(0, 0, W, H).data); }])(); break;
      default: await (rnd() < .3 ? new Promise(r => setTimeout(r, 0)) : null);   // the page lets go of the thread
    }
  }
  if (rnd() < .5) await null;
  L.forEach(l => { l.g.save(); l.g.resetTransform(); mark(l.g.getImageData(0, 0, l.c.width, l.c.height).data); });
  return { marks, reads: JSON.stringify(reads), rough };
};

const pixels = i => { const d = window.__kept[i]; let s = ''; for (let k = 0; k < d.length; k += 8192) s += String.fromCharCode.apply(null, d.subarray(k, k + 8192)); return btoa(s); };
// How far apart two pictures are at most, as they are painted (a colour counts by how opaque it is).
const apart = (x, y) => { let most = 0; for (let k = 0; k < x.length; k += 4) { const p = x[k + 3], q = y[k + 3]; if (p === 255 && q === 255) { for (let c = 0; c < 3; c++) most = Math.max(most, Math.abs(x[k + c] - y[k + c])); continue; }
  most = Math.max(most, Math.abs(p - q)); for (let c = 0; c < 3; c++) most = Math.max(most, Math.abs(Math.round(x[k + c] * p / 255) - Math.round(y[k + c] * q / 255))); } return most; };

const PAGE = `<!doctype html><meta charset=utf-8><style>@keyframes t{to{transform:translateX(9px)}}.hop{animation:t 1s infinite}.chrono.urgent{animation:t 1s infinite}</style>
<div class=monde__crt id=crt>x</div><div class=frise__crt id=crt2>x</div><i class=verdict-reflet id=shine>x</i><div class=hop id=hop>x</div><div class="chrono urgent" id=urgent>x<span id=bar style="transition:transform .1s linear">x</span></div>
<div class=verdict-tete id=head style="animation:gild 1s infinite">x</div><button id=b>press</button>`;
async function open(browser, ours, extra) {
  const ctx = await browser.newContext({ viewport: { width: 960, height: 540 }, deviceScaleFactor: 2 });
  if (extra) await ctx.addInitScript(extra);
  if (ours) await ctx.addInitScript({ content: script });
  const p = await ctx.newPage(); const errors = []; p.on('pageerror', e => errors.push(String(e)));
  await p.route('**/*', r => r.fulfill({ contentType: 'text/html', body: PAGE })); await p.goto('https://wonderhop.io/');
  return { p, errors, close: () => ctx.close() };
}

(async () => {
  const browser = await chromium.launch();
  // The same drawings, by the browser alone and by ours, side by side.
  const lanes = 2, seeds = [...Array(PROGRAMS).keys()].map(i => i + FROM); let off = 0, near = 0, reads = 0, gathered = 0, copies = 0, skipped = 0;
  await Promise.all([...Array(lanes).keys()].map(async lane => {
    const A = await open(browser, false), B = await open(browser, true);
    for (const seed of seeds.filter(s => s % lanes === lane)) {
      const [a, b] = await Promise.all([A.p.evaluate(draw, seed), B.p.evaluate(draw, seed)]); let most = a.marks.length === b.marks.length ? 0 : 999;
      for (let i = 0; i < a.marks.length && most < 999; i++) if (a.marks[i] !== b.marks[i]) { const [x, y] = await Promise.all([A.p.evaluate(pixels, i), B.p.evaluate(pixels, i)]); most = Math.max(most, apart(Buffer.from(x, 'base64'), Buffer.from(y, 'base64'))); }
      if (most > 2) { off++; if (off <= 5) console.log(`     drawing ${seed}${a.rough ? ' (between dots)' : ''}: off by up to ${most}`); } else if (most > 0) near++;
      if (a.reads !== b.reads) { reads++; if (reads <= 3) console.log(`     drawing ${seed}: read back\n       ${a.reads.slice(0, 300)}\n       ${b.reads.slice(0, 300)}`); }
    }
    const st = await B.p.evaluate(() => window.__couchRects); gathered += st.gathered; copies += st.copies; skipped += st.skipped;
    if (A.errors.length !== B.errors.length || B.errors.length) ok(false, `errors in the page: ${B.errors.slice(0, 3).join(' | ')}`);
    await A.close(); await B.close();
  }));
  ok(off === 0, `${PROGRAMS} random drawings: every canvas, in the middle and at the end, is as the browser alone draws it (${off} are not)`);
  ok(near <= Math.max(1, PROGRAMS / 100), `to the last bit, but for the browser's own rounding of see-through dots in ${near} of them`);
  ok(reads === 0, `the colours and modes the page reads back are the same too (${reads} differ)`);
  ok(gathered > PROGRAMS * 50 && copies > PROGRAMS * 10 && skipped > PROGRAMS / 4, `and the lighter way was really taken (${gathered} rectangles put together, ${copies} of them small copies, ${skipped} layers skipped)`);

  // What is outside costs next to nothing, and layers are painted only where they hold something.
  const t = await open(browser, true);
  const m = await t.p.evaluate(async () => {
    const mk = () => { const c = document.createElement('canvas'); c.width = 360; c.height = 203; return c.getContext('2d'); }; const g = mk(), l = mk(), e = mk(), s0 = { ...window.__couchRects };
    g.fillStyle = '#204060'; for (let i = 0; i < 100000; i++) g.fillRect(400 + i % 50, i % 200, 1, 1);
    await null; const outside = window.__couchRects.plain + window.__couchRects.gathered - s0.plain - s0.gathered;
    l.fillStyle = '#a0b0c0'; l.fillRect(30, 40, 12, 9); g.drawImage(l.canvas, 5, 5); const cropped = window.__couchRects.cropped - s0.cropped; g.drawImage(e.canvas, 0, 0); const skipped = window.__couchRects.skipped - s0.skipped;
    return { outside, cropped, skipped, px: [...g.getImageData(35, 45, 1, 1).data].join(), dpr: devicePixelRatio, level: localStorage.getItem('wh-niveau-graphique') };
  });
  ok(m.outside === 0, `a hundred thousand rectangles outside the canvas: none is painted (${m.outside})`);
  ok(m.cropped === 1 && m.px === '160,176,192,255', `a layer with one small thing is painted only there, in its place (${m.px})`);
  ok(m.skipped === 1, 'an empty layer is not painted at all');
  ok(m.dpr === 0.75, `the page is told of fewer dots (${m.dpr})`);
  ok(/leger/.test(m.level || ''), `the site's own lighter setting is asked for (${m.level})`);
  const st = await t.p.evaluate(() => { const cs = id => getComputedStyle(document.getElementById(id)); return { crt: cs('crt').display, crt2: cs('crt2').display, shine: cs('shine').display, hop: cs('hop').animationIterationCount, urgent: cs('urgent').animationIterationCount, bar: cs('bar').transitionProperty, head: cs('head').animationName }; });
  ok(st.crt === 'none' && st.crt2 === 'none' && st.shine === 'none', `scan lines gone in every journey, and the shine over the verdict (${st.crt}, ${st.crt2}, ${st.shine})`);
  ok(st.hop === '1' && st.urgent === 'infinite' && st.bar === 'none' && st.head === 'none', `a hopping logo hops once, the clock that runs out keeps beating, its bar goes by steps, the gold stands still (${[st.hop, st.urgent, st.bar, st.head].join()})`);
  // A choice the people made in the game itself stays.
  const kept = await open(browser, true, () => { try { localStorage.setItem('wh-niveau-graphique', '{"n":"fort","a":20}'); } catch (e) {} });
  ok(/fort/.test(await kept.p.evaluate(() => localStorage.getItem('wh-niveau-graphique'))), 'a level already chosen on this TV stays'); await kept.close();

  // The pace.
  const pace = (busy, secs, p = t.p) => p.evaluate(([busy, secs]) => new Promise(done => {
    let n = 0, stop = false; const waits = []; const ch = new MessageChannel(); let at = 0; ch.port1.onmessage = () => waits.push(performance.now() - at); const tick = setInterval(() => { at = performance.now(); ch.port2.postMessage(0); }, 23);
    const frame = () => { if (stop) return; n++; const x = performance.now(); while (performance.now() - x < busy); requestAnimationFrame(frame); }; requestAnimationFrame(frame);
    setTimeout(() => { stop = true; clearInterval(tick); waits.sort((a, b) => a - b); done({ rate: n / secs, wait: waits[waits.length >> 1] }); }, secs * 1000);
  }), [busy, secs]);
  await t.p.evaluate(TAKE); const light = await pace(2, 2), sample = (await t.p.evaluate(TAKE)).split(',').map(Number);
  ok(light.rate > 24 && light.rate <= 31.5, `a light scene: about thirty pictures a second and no more (${light.rate.toFixed(1)})`);
  ok(sample.length === 3 && sample[0] > 1900 && Math.abs(sample[1] / (sample[0] / 1000) - light.rate) < 4 && sample[2] >= sample[1] * 2, `the report's numbers: time, pictures, their cost (${sample.join()})`);
  // The browser is asked for a frame only when a picture is due: every other one would put the whole screen together for nothing.
  const counted = await open(browser, true, () => { const r = window.requestAnimationFrame; window.__asked = 0; window.requestAnimationFrame = function (cb) { window.__asked++; return r.call(window, cb); }; });
  const f = await counted.p.evaluate(() => new Promise(done => { let n = 0; const a = window.__asked, frame = () => { n++; if (n < 50) requestAnimationFrame(frame); else done({ n, asked: window.__asked - a }); }; requestAnimationFrame(frame); }));
  ok(f.asked <= f.n * 1.1, `a frame of the browser for every picture, and none besides (${f.asked} for ${f.n})`); await counted.close();
  const heavy = await pace(60, 3);
  ok(heavy.rate > 8 && heavy.rate < 14.8, `pictures of 60 ms each: a rest after every one (${heavy.rate.toFixed(1)} a second; left alone 15 to 16)`);
  ok(heavy.wait < 45, `and what cannot wait gets in between (a call waits ${heavy.wait.toFixed(0)} ms)`);
  // A page that prepares something in small slices, sent back to back (this one does, as a journey starts): its queue is never empty. (Our own
  // steps between two pictures used to wait in it, and there were 24 a second.)
  const busy = await open(browser, true), beside = await busy.p.evaluate(() => new Promise(done => {
    let n = 0, stop = false, work = 0; const busy = ms => { const x = performance.now(); while (performance.now() - x < ms); }, ch = new MessageChannel();
    ch.port1.onmessage = () => { if (stop) return; const x = performance.now(); busy(5); work += performance.now() - x; ch.port2.postMessage(0); };
    const e = document.createElement('canvas'); e.width = 720; e.height = 405; e.style.cssText = 'position:fixed;left:0;top:0;width:100%;height:100%;z-index:9'; document.body.replaceChildren(e); // (nothing else that moves: that would keep the browser's frames coming)
    const g = e.getContext('2d');
    const frame = () => { if (stop) { e.remove(); return; } n++; g.fillStyle = `rgb(${n * 7 % 255},90,120)`; g.fillRect(n % 700, 20, 60, 60); busy(20); requestAnimationFrame(frame); }; requestAnimationFrame(frame);
    setTimeout(() => { n = work = 0; const x = performance.now(); ch.port2.postMessage(0); setTimeout(() => { stop = true; const all = performance.now() - x; done({ rate: n / all * 1000, share: work / all }); }, 2000); }, 400);
  }));
  await busy.close();
  ok(beside.rate > 27, `while the page prepares things in the background without a pause: still about thirty a second (${beside.rate.toFixed(1)})`);
  ok(beside.share > 0.25, `and the preparing gets on (${(beside.share * 100).toFixed(0)}% of the time)`);
  // An older browser, which knows nothing of tasks that go first.
  const old = await open(browser, true, () => { Object.defineProperty(window, 'scheduler', { configurable: true, value: undefined }); }), plain = await pace(2, 1.5, old.p);
  ok(plain.rate > 24 && plain.rate <= 32 && !old.errors.length, `an older browser: the same pace (${plain.rate.toFixed(1)})`); await old.close();
  const rules = await t.p.evaluate(async () => {
    const wait = ms => new Promise(r => setTimeout(r, ms)), log = [];
    const a = requestAnimationFrame(() => log.push('a')), b = requestAnimationFrame(() => log.push('b')); cancelAnimationFrame(b); await wait(150);
    let d; requestAnimationFrame(() => { log.push('c'); cancelAnimationFrame(d); requestAnimationFrame(t => log.push(typeof t)); }); d = requestAnimationFrame(() => log.push('d')); await wait(200);
    let thrown = 0; addEventListener('error', e => { thrown++; e.preventDefault(); }); requestAnimationFrame(() => { throw new Error('page'); }); requestAnimationFrame(() => log.push('e')); await wait(150);
    let type = ''; try { requestAnimationFrame(5); } catch (e) { type = e.name; } return { log: log.join(), ids: typeof a === 'number' && a > 0 && b !== a, thrown, type };
  });
  ok(rules.log === 'a,c,number,e' && rules.ids && rules.thrown === 1 && rules.type === 'TypeError', `asking, taking back (before, and from within a picture), a mistake in the page: as the browser does it (${JSON.stringify(rules)})`);
  // Run again (a changed zoom runs the display script on the page that is there): nothing twice.
  const twice = await t.p.evaluate(src => { const f = CanvasRenderingContext2D.prototype.fillRect, r = requestAnimationFrame; (0, eval)(src); return f === CanvasRenderingContext2D.prototype.fillRect && r === requestAnimationFrame && document.querySelectorAll('#couch-display-css').length === 1; }, script);
  ok(twice, 'run twice it is there once');
  await t.close(); await browser.close();
  console.log(bad ? `\n${bad} FAILED` : '\nall passed');
  process.exit(bad ? 1 : 0);
})().catch(e => { console.log('FAIL ' + String(e).slice(0, 600)); process.exit(1); });
