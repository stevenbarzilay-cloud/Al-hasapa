// Real-Chromium check of the script that looks after a page's sound on the TV (SoundScript): a page that asks for no particular audio
// buffer gets a longer one, a page that asks for a long one keeps its own, nothing about the audio context looks different to the
// page, and the numbers for the report come out in the shape the app reads. And the lighter, louder sound one site gets (Wonderhop).
// The same for the script that counts how hard a page works the box (PageBusy).
// 1) ./gradlew :app:testPhoneDebugUnitTest --tests "app.couch.alhasapa.player.*"           (writes app/build/display-scripts/sound-*.js, busy-*.js)
// 2) node tools/sound_check.cjs app/build/display-scripts                                    (needs the `playwright` package)
const { chromium } = require('playwright');
const fs = require('fs');
const dir = process.argv[2];
const TAKE = fs.readFileSync(dir + '/sound-take.js', 'utf8');
let bad = 0;
const ok = (c, m) => { console.log((c ? 'ok   ' : 'FAIL ') + m); if (!c) bad++; };
// One second of silence as a WAV file, for an <audio> that really plays.
const wav = (() => { const n = 8000, b = Buffer.alloc(44 + n, 128); b.write('RIFF', 0); b.writeUInt32LE(36 + n, 4); b.write('WAVEfmt ', 8); b.writeUInt32LE(16, 16);
  b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22); b.writeUInt32LE(8000, 24); b.writeUInt32LE(8000, 28); b.writeUInt16LE(1, 32); b.writeUInt16LE(8, 34); b.write('data', 36); b.writeUInt32LE(n, 40); return b; })();

async function page(browser, mode) {
  const ctx = await browser.newContext();
  if (mode) await ctx.addInitScript({ content: fs.readFileSync(`${dir}/sound-${mode}.js`, 'utf8') });
  const p = await ctx.newPage(); const errors = []; p.on('pageerror', e => errors.push(String(e)));
  await p.route('**/*', r => r.request().url().endsWith('.wav') ? r.fulfill({ contentType: 'audio/wav', body: wav })
    : r.fulfill({ contentType: 'text/html', body: '<!doctype html><meta charset=utf-8><video id=v></video>' }));
  await p.goto('https://game.test/');
  return { p, errors, close: () => ctx.close() };
}
const probe = () => {
  const lat = o => { const c = o === undefined ? new AudioContext() : new AudioContext(o); const b = c.baseLatency; c.close(); return b; };
  const a = new AudioContext();
  class Mine extends AudioContext { hello() { return 'hi'; } }
  const m = new Mine();
  const errs = {};
  try { new AudioContext({ sampleRate: 1 }); errs.rate = 'none'; } catch (e) { errs.rate = e.name; }
  try { new AudioContext(5); errs.type = 'none'; } catch (e) { errs.type = e.name; }
  return {
    plain: a.baseLatency, interactive: lat({ latencyHint: 'interactive' }), balanced: lat({ latencyHint: 'balanced' }), short: lat({ latencyHint: 0.02 }),
    playback: lat({ latencyHint: 'playback' }), long: lat({ latencyHint: 0.3 }), rateKept: new AudioContext({ sampleRate: 22050 }).sampleRate,
    is: [a instanceof AudioContext, a instanceof BaseAudioContext, a.constructor === window.AudioContext, Object.prototype.toString.call(a), AudioContext.name,
      typeof AudioContext.prototype.createGain, 'createStereoPanner' in AudioContext.prototype].join(),
    sub: [m.hello(), m instanceof Mine, m instanceof AudioContext].join(), subLatency: m.baseLatency, errs,
  };
};

(async () => {
  const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
  const bare = await page(browser, null); const B = await bare.p.evaluate(probe); await bare.close();
  ok(B.plain < B.playback && B.playback < B.long, `this browser: no hint ${ms(B.plain)}, "playback" ${ms(B.playback)}, 0.3 s ${ms(B.long)}`);

  for (const mode of ['playback', 'long', 'page']) {
    const t = await page(browser, mode); const R = await t.p.evaluate(probe);
    const want = mode === 'playback' ? B.playback : mode === 'long' ? R.long : B.plain;
    if (mode === 'long') ok(R.plain > B.playback * 3, `long: a page that asks for nothing gets the longest buffer (${ms(R.plain)})`);
    else ok(R.plain === want, `${mode}: a page that asks for nothing gets ${ms(R.plain)} (wanted ${ms(want)})`);
    if (mode !== 'page') {
      ok(R.interactive === R.plain && R.balanced === R.plain && R.short === R.plain, `${mode}: so does one that asks for the least delay ("interactive", "balanced", 20 ms)`);
      ok(R.subLatency === R.plain, `${mode}: and a page's own class built on AudioContext`);
    } else ok(R.interactive === B.interactive && R.short === B.short && R.playback === B.playback, 'page: every wish of the page is left as it is');
    ok(R.long === B.long, `${mode}: a page that asks for a longer buffer than ours keeps its own (${ms(R.long)})`);
    if (mode === 'playback') ok(R.playback === B.playback, 'playback: a page that asks for "playback" itself gets just that');
    ok(R.rateKept === 22050, `${mode}: the page's other wishes (the sample rate) are passed on`);
    ok(R.is === B.is && R.sub === B.sub, `${mode}: to the page an audio context is what it always was (${R.is}; ${R.sub})`);
    ok(R.errs.rate === B.errs.rate && R.errs.type === B.errs.type, `${mode}: a wrong wish fails exactly as it would (${R.errs.rate}, ${R.errs.type})`);

    // The numbers for the report.
    await t.p.evaluate(async () => {
      const c = new AudioContext(); const o = c.createOscillator(); o.connect(c.destination); o.start(); window.__c = c;
      const a = new Audio('https://game.test/one.wav'); await a.play(); window.__a = a;
    });
    await t.p.waitForTimeout(1500);
    const line = await t.p.evaluate(TAKE);
    const f = line.split(',');
    ok(f.length === 21 && f[0] === mode && f.slice(1).every(x => /^-?\d+$/.test(x)) && f[20] === '0', `${mode}: the report line is the mode and 20 whole numbers (${line})`);
    ok(Number(f[1]) >= 1 && Number(f[2]) >= 1 && Number(f[3]) > 8000, `${mode}: it counts the page's audio contexts and their rate`);
    ok(Number(f[12]) === 1 && Number(f[14]) === 1, `${mode}: one <audio> that was played (though it is not in the page) and one <video> that is`);
    ok(Number(f[6]) === 1 ? Number(f[8]) >= 0 && Number(f[7]) >= 5 : Number(f[8]) === -1, `${mode}: gaps are counted where the browser counts them (${f[6] === '1' ? f[8] + ' in ' + f[7] / 10 + ' s' : 'not in this browser'})`);
    ok(t.errors.length === 0, `${mode}: no errors in the page (${t.errors.join(' | ') || 'none'})`);
    // Running it again (a WebView without document-start scripts runs it as each page begins) changes nothing.
    const before = await t.p.evaluateHandle(() => window.AudioContext);
    await t.p.evaluate(fs.readFileSync(`${dir}/sound-${mode}.js`, 'utf8'));
    ok(await t.p.evaluate(b => window.AudioContext === b && typeof window.__couchSound.take === 'function', before), `${mode}: run twice, it is there once`);
    await t.close();
  }
  // The lighter sound (Wonderhop): computed at 24 kHz, a long echo cut short and to one channel, all of it twice as loud but never harsh.
  {
    const t = await page(browser, 'light');
    const R = await t.p.evaluate(async () => {
      const wait = ms => new Promise(r => setTimeout(r, ms)), steps = [], mk = BaseAudioContext.prototype.createWaveShaper;
      BaseAudioContext.prototype.createWaveShaper = function () { const w = mk.call(this); steps.push(w); return w; };
      const c = new AudioContext(), own = new AudioContext({ sampleRate: 44100 }), step = new AudioContext({ renderSizeHint: 256 }), out = { rate: c.sampleRate, own: own.sampleRate, quanta: [c.renderQuantumSize, own.renderQuantumSize, step.renderQuantumSize].join() }; step.close();
      const hall = (x, secs, ch) => { const b = x.createBuffer(ch, Math.round(secs * x.sampleRate), x.sampleRate); for (let k = 0; k < ch; k++) b.getChannelData(k).fill(k ? -.5 : .5); return b; };
      const long = c.createConvolver(), b = hall(c, 3.2, 2); long.buffer = b; out.same = long.buffer === b;
      const short = c.createConvolver(), sb = hall(c, .5, 2); short.buffer = sb; out.shortSame = short.buffer === sb; long.buffer = null; out.none = long.buffer === null; long.buffer = b;
      // A tone, heard where it goes out; then taken off the speakers.
      const at = async (freq, gain) => { const o = c.createOscillator(), g = c.createGain(), a = c.createAnalyser(); a.fftSize = 2048; o.frequency.value = freq; g.gain.value = gain; const back = o.connect(g).connect(c.destination); o.start(); await wait(0); steps[0].connect(a); await wait(350);
        const d = new Float32Array(2048); a.getFloatTimeDomainData(d); let m = 0; for (const v of d) m = Math.max(m, Math.abs(v)); g.disconnect(c.destination); await wait(150); a.getFloatTimeDomainData(d); let q = 0; for (const v of d) q = Math.max(q, Math.abs(v)); steps[0].disconnect(a); o.stop(); return { m, q, back: back === c.destination }; };
      out.quiet = await at(300, .1); out.loud = await at(300, 1); out.steps = steps.length;
      // Sound computed ahead, for a file or a buffer, is left alone: its rate, its echo and how loud it is.
      const off = new OfflineAudioContext(2, 48000 * 2, 48000), k = off.createConvolver(), s = off.createBufferSource(), one = off.createBuffer(1, 1, 48000); one.getChannelData(0)[0] = 1; s.buffer = one; k.normalize = false; k.buffer = hall(off, 1.6, 2); s.connect(k).connect(off.destination); s.start();
      const r = await off.startRendering(), d = r.getChannelData(1); let last = 0; for (let i = 0; i < d.length; i++) if (Math.abs(d[i]) > .01) last = i; out.offline = { secs: last / 48000, v: d[24000], ch: r.numberOfChannels };
      return out;
    });
    ok(R.rate === 24000 && R.own === 44100, `light: computed at 24 kHz, unless the page asks for a rate itself (${R.rate}, ${R.own})`);
    ok(R.quanta === '1024,1024,256', `light: and in large steps, unless the page says how large (${R.quanta})`);
    ok(R.same && R.shortSame && R.none, 'light: the page still finds the echo it gave, and none after taking it out');
    ok(Math.abs(R.quiet.m - .2) < .02, `light: a quiet tone goes out twice as loud (0.1 became ${R.quiet.m.toFixed(2)})`);
    ok(R.loud.m > .9 && R.loud.m < 1, `light: a loud one is rounded off below the most there is (1 became ${R.loud.m.toFixed(2)})`);
    ok(R.quiet.q < .001 && R.quiet.back && R.steps === 1, 'light: taking a sound off the speakers works as always, and there is one step for the whole page');
    ok(Math.abs(R.offline.secs - 1.6) < .02 && Math.abs(R.offline.v + .5) < .01, `light: sound computed ahead is not touched (an echo of ${R.offline.secs.toFixed(2)} s)`);
    // How long the echo really is: a click through it, as the speakers get it.
    const ring = await t.p.evaluate(async () => {
      const c = new AudioContext(), k = c.createConvolver(), g = c.createGain(), b = c.createBuffer(2, c.sampleRate * 3, c.sampleRate); b.getChannelData(0).fill(.5); b.getChannelData(1).fill(.5); k.normalize = false; k.buffer = b;
      const a = c.createAnalyser(); a.fftSize = 512; k.connect(a); k.connect(g); g.gain.value = 0; g.connect(c.destination); const s = c.createBufferSource(), one = c.createBuffer(1, 1, c.sampleRate); one.getChannelData(0)[0] = 1; s.buffer = one; s.connect(k); await c.resume(); s.start(); const t0 = c.currentTime, d = new Float32Array(512); let last = 0, early = 0;
      while (c.currentTime - t0 < 1.6) { a.getFloatTimeDomainData(d); const v = Math.max(...d.map(Math.abs)); if (v > .002) last = c.currentTime - t0; if (c.currentTime - t0 > .08 && c.currentTime - t0 < .45) early = Math.max(early, v); await new Promise(r => setTimeout(r, 15)); }
      return { last, early };
    });
    ok(ring.last > .5 && ring.last < 1.05 && ring.early > .1, `light: an echo of 3 seconds rings for under one (${ring.last.toFixed(2)} s), and is strong at first (${ring.early.toFixed(2)})`);
    const u = await page(browser, 'light'); await u.p.evaluate(async () => { const c = new AudioContext(), o = c.createOscillator(); o.connect(c.destination); o.start(); await new Promise(r => setTimeout(r, 300)); });
    const f = (await u.p.evaluate(TAKE)).split(','); await u.close();
    ok(f.length === 21 && f[0] === 'long' && f[3] === '24000' && Number(f[4]) > 100, `light: the report line has the new rate and the longest buffer (${f.slice(0, 7).join()})`);
    // Gaps that go on: the echo goes, and only then. (The browser's own count is played by the page here.)
    const v = await page(browser, 'light'); const D = await v.p.evaluate(async TAKE => {
      let gaps = 3; const c = new AudioContext(), wait = ms => new Promise(r => setTimeout(r, ms)); Object.defineProperty(c, 'playbackStats', { get: () => ({ underrunEvents: gaps, underrunDuration: gaps * .02, totalDuration: c.currentTime, averageLatency: .2, maximumLatency: .3 }) });
      const hall = () => { const b = c.createBuffer(1, c.sampleRate, c.sampleRate); b.getChannelData(0).fill(.5); return b; }, k = c.createConvolver(), b = hall(), a = c.createAnalyser(); k.normalize = false; k.buffer = b; a.fftSize = 2048; k.connect(a); k.connect(c.destination);
      const ring = async k => { const s = c.createBufferSource(), one = c.createBuffer(1, 1, c.sampleRate); one.getChannelData(0)[0] = .2; s.buffer = one; s.connect(k); s.start(); let m = 0; const d = new Float32Array(2048), t = performance.now(); while (performance.now() - t < 700) { a.getFloatTimeDomainData(d); m = Math.max(m, ...d.map(Math.abs)); await wait(20); } return m; };
      const out = { before: await ring(k) }; await wait(2600); gaps = 6; await wait(2200); out.few = (0, eval)(TAKE).split(',')[20]; out.still = await ring(k); gaps = 7; await wait(2300); out.dry = (0, eval)(TAKE).split(',')[20]; out.after = await ring(k); out.same = k.buffer === b;
      const n = c.createConvolver(), nb = hall(); n.normalize = false; n.buffer = nb; n.connect(a); out.fresh = await ring(n); out.freshSame = n.buffer === nb; return out;
    }, TAKE);
    ok(D.before > .02 && D.few === '0' && D.still > .02, `light: a few gaps change nothing (the echo ${D.before.toFixed(2)}, then ${D.still.toFixed(2)})`);
    ok(D.dry === '1' && D.after < .001 && D.fresh < .001 && D.same && D.freshSame && v.errors.length === 0, `light: four more within ten seconds, and the echo goes, for a new one too; the page still finds what it gave (${D.after}, ${D.fresh})`); await v.close();
    const once = await t.p.evaluate(src => { const c = AudioNode.prototype.connect, k = Object.getOwnPropertyDescriptor(ConvolverNode.prototype, 'buffer').set; (0, eval)(src); return c === AudioNode.prototype.connect && k === Object.getOwnPropertyDescriptor(ConvolverNode.prototype, 'buffer').set; }, fs.readFileSync(`${dir}/sound-light.js`, 'utf8'));
    ok(once && t.errors.length === 0, `light: run twice it is there once, and no errors in the page (${t.errors.join(' | ') || 'none'})`);
    await t.close();
  }
  // The load script (PageBusy): the browser's own count of long tasks, added up; a second take starts from nothing.
  if (fs.existsSync(dir + '/busy-install.js')) {
    const INSTALL = fs.readFileSync(dir + '/busy-install.js', 'utf8'), BUSY = fs.readFileSync(dir + '/busy-take.js', 'utf8');
    const ctx = await browser.newContext(); await ctx.addInitScript({ content: INSTALL });
    const p = await ctx.newPage(); const errors = []; p.on('pageerror', e => errors.push(String(e)));
    await p.route('**/*', r => r.fulfill({ contentType: 'text/html', body: '<!doctype html><meta charset=utf-8><p>game</p>' }));
    await p.goto('https://game.test/'); await p.waitForTimeout(300);
    const idle = (await p.evaluate(BUSY)).split(',').map(Number);
    ok(idle.length === 5 && idle[4] === 1 && idle[0] > 200 && idle[2] < 200, `load: an idle page has (next to) nothing to count (${idle.join()})`);
    await p.evaluate(() => new Promise(done => { let n = 0; const work = () => { const t = performance.now(); while (performance.now() - t < 120); if (++n < 5) setTimeout(work, 10); else setTimeout(done, 100); }; work(); }));
    const busy = (await p.evaluate(BUSY)).split(',').map(Number);
    ok(busy[1] >= 4 && busy[2] >= 450 && busy[2] <= busy[0] && busy[3] >= 100, `load: five pieces of work of 120 ms each are counted (${busy.join()})`);
    await p.waitForTimeout(300);
    const after = (await p.evaluate(BUSY)).split(',').map(Number);
    ok(after[1] === 0 && after[2] === 0, `load: the next look starts from nothing (${after.join()})`);
    await p.evaluate(INSTALL);
    ok((await p.evaluate(BUSY)).split(',').length === 5 && errors.length === 0, 'load: run twice it is there once, and no errors in the page');
    await ctx.close();
  }
  await browser.close();
  console.log(bad ? `\n${bad} FAILED` : '\nall good');
  process.exit(bad ? 1 : 0);
})();
function ms(s) { return Math.round(s * 1000) + ' ms'; }
