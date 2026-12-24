// Real-Chromium check of the sounds from memory (SoundBank), with sounds of our own: a page plays a tune with every kind of part Wonderhop
// uses, once as it is and once with the script, both recorded on their way to the speakers. What comes out must be as loud, at the same
// moments and with the same notes; the page must be told that its sounds ended; it can stop them, silence them and go wrong as before.
// With the script the sound is computed 1024 values at a time, as SoundScript asks for on the TV; without it 128, the browser's own way.
// 1) ./gradlew :app:testPhoneDebugUnitTest --tests "app.couch.alhasapa.player.*"           (writes app/build/display-scripts/bank*.js)
// 2) node tools/bank_check.cjs app/build/display-scripts                                     (needs the `playwright` package)
const { chromium } = require('playwright');
const fs = require('fs');
const dir = process.argv[2], BANK = fs.readFileSync(dir + '/bank.js', 'utf8'), TAKE = fs.readFileSync(dir + '/bank-take.js', 'utf8');
let bad = 0;
const ok = (c, m) => { console.log((c ? 'ok   ' : 'FAIL ') + m); if (!c) bad++; };
const PAGE = `<!doctype html><meta charset=utf-8><script>
const wait=ms=>new Promise(r=>setTimeout(r,ms));
const REC="registerProcessor('rec',class extends AudioWorkletProcessor{constructor(){super();this.b=new Float32Array(2400);this.n=0;this.at=0;this.f=-1;this.miss=0}process(i,o){const x=i[0][0],m=o[0][0].length,e=this.f+m;if(this.f<0||currentFrame===e||this.miss>2){this.f=currentFrame;this.miss=0}else{this.f=e;this.miss++}if(this.n===0)this.at=this.f;for(let k=0;k<m;k++)this.b[this.n+k]=x?x[k]:0;this.n+=m;if(this.n+m>2400){this.port.postMessage([this.at,this.b.slice(0,this.n)]);this.n=0}return true}});";
// A sound context whose every sample is kept: the recorder is a script of its own on the sound's thread, so nothing of it depends on how busy the page is.
// (On a busy computer the browser now and then tells it the last step's time once more, so it counts for itself.)
async function studio(){
  const c=new AudioContext({sampleRate:24000,latencyHint:'playback',renderSizeHint:window.STEP||(window.__couchBank?1024:128)}); await c.audioWorklet.addModule(URL.createObjectURL(new Blob([REC],{type:'text/javascript'})));
  const tap=new AudioWorkletNode(c,'rec'), bus=c.createGain(), rec=[]; tap.port.onmessage=e=>rec.push(e.data); bus.gain.value=.5; bus.connect(tap); tap.connect(c.destination); await c.resume();
  return {c,bus,rec,take:async(from,secs)=>{await wait(150);const n=Math.round(secs*24000),out=new Float32Array(n),f=Math.round(from*24000);for(const [at,d] of rec) for(let j=0;j<d.length;j++) if(at+j>=f&&at+j<f+n) out[at+j-f]=d[j];return out}};
}
function band(c){
  const noise=c.createBuffer(1,48000,24000), d=noise.getChannelData(0); let r=1; for(let i=0;i<d.length;i++){r=(r*16807)%2147483647;d[i]=r/1073741823.5-1}
  const pulse=c.createPeriodicWave(new Float32Array([0,.4,.2,.1]),new Float32Array([0,.3,.2,.1])), B={ended:0,n:0};
  const env=(p,t,top,a,d)=>{p.setValueAtTime(1e-4,t);p.exponentialRampToValueAtTime(top,t+a);p.exponentialRampToValueAtTime(1e-4,t+a+d);p.setValueAtTime(0,t+a+d+.005);return t+a+d+.01};
  B.piano=(bus,t,f,v)=>{B.n++;const a=c.createGain(),e=env(a.gain,t,.3*v,.003,1.2),l=c.createBiquadFilter();l.type='lowpass';l.Q.value=.7;l.frequency.setValueAtTime(f*8,t);l.frequency.exponentialRampToValueAtTime(f*4,t+.2);l.connect(a);a.connect(bus);const all=[a,l];let o1;
    ['triangle','sawtooth','sine'].forEach((k,i)=>{const o=c.createOscillator();o.type=k;o.frequency.value=f*(i===2?2:1);o.detune.value=i*4;const g=c.createGain();g.gain.value=[1,.3,.4][i];o.connect(g).connect(l);o.start(t);o.stop(e);all.push(o,g);o1=o1||o});o1.onended=()=>{B.ended++;all.forEach(n=>n.disconnect())};return {out:a,src:o1}};
  B.bell=(bus,t,f,v)=>{B.n++;const a=c.createGain(),e=env(a.gain,t,.2*v,.004,1.6),m=c.createOscillator();m.frequency.value=f*3.5;const g=c.createGain();g.gain.setValueAtTime(f*2,t);g.gain.exponentialRampToValueAtTime(f*.04,t+.8);m.connect(g);const o=c.createOscillator();o.frequency.value=f;g.connect(o.frequency);o.connect(a);a.connect(bus);m.start(t);o.start(t);m.stop(e);o.stop(e);o.onended=()=>B.ended++};
  B.hat=(bus,t,v)=>{B.n++;const s=c.createBufferSource();s.buffer=noise;s.loop=true;s.start(t,.25);const h=c.createBiquadFilter();h.type='highpass';h.frequency.value=5000;h.Q.value=.7;const a=c.createGain(),e=env(a.gain,t,.2*v,.001,.09);s.stop(e);s.connect(h).connect(a).connect(bus);s.onended=()=>B.ended++};
  B.flute=(bus,t,f,v,d)=>{B.n++;const a=c.createGain();a.gain.setValueAtTime(1e-4,t);a.gain.exponentialRampToValueAtTime(.2*v,t+.08);a.gain.exponentialRampToValueAtTime(.16*v,t+.4);a.gain.setValueAtTime(.16*v,t+d);a.gain.exponentialRampToValueAtTime(1e-4,t+d+.2);const e=t+d+.21,o=c.createOscillator();o.setPeriodicWave(pulse);o.frequency.setValueAtTime(f*.96,t);o.frequency.exponentialRampToValueAtTime(f,t+.09);
    const l=c.createOscillator();l.frequency.value=5;const g=c.createGain();g.gain.setValueAtTime(0,t);g.gain.linearRampToValueAtTime(0,t+.2);g.gain.linearRampToValueAtTime(14,t+.5);l.connect(g);g.connect(o.detune);l.start(t);l.stop(e);o.connect(a).connect(bus);o.start(t);o.stop(e);o.onended=()=>B.ended++};
  B.tone=(bus,t,f,d)=>{B.n++;const o=c.createOscillator(),g=c.createGain();o.frequency.value=f;g.gain.value=.4;o.connect(g).connect(bus);o.start(t);if(d) o.stop(t+d);o.onended=()=>B.ended++;return {out:g,src:o}};
  return B;
}
// The tune, planned as such pages do it: every 50 ms, up to 0.3 s beyond the sound's clock. Every note begins at a fixed moment, and with one of the
// blocks the browser computes sound in (in the middle of one, its own oscillators begin a little differently each time), so two recordings can be laid on each other.
window.tune=async()=>{
  const {c,bus,rec,take}=await studio(), B=band(c), step=.256, T=2.56, planned=[]; let i=0;
  await new Promise(done=>{const id=setInterval(()=>{const until=c.currentTime+.3;while(i<20&&T+i*step<until){const t=T+i*step,f=220*2**([0,3,5,7,10][i%5]/12);if(i%2===0) B.piano(bus,t,f,.7+.3*((i*7)%5)/4);if(i%4===1) B.bell(bus,t,f*2,.8);B.hat(bus,t,i%2?.5:1);if(i%8===4) B.flute(bus,t,f*2,.8,.7);planned.push(t-c.currentTime);i++}if(i>=20){clearInterval(id);done()}},50)});
  while(c.currentTime<T+20*step+2) await wait(50); const out=await take(T,20*step+1.8);
  return {out:Array.from(out,x=>Math.round(x*1e5)/1e5),n:B.n,ended:B.ended,planned:planned.map(x=>+x.toFixed(2)),bank:window.__couchBank?__couchBank.take():''};
};
// What a page can do to a sound it asked for: stop it early, silence it, before it is heard and while it is; and a sound without an end.
window.hands=async()=>{
  const {c,bus,take}=await studio(), B=band(c), out={}; const lvl=(d,a,b)=>{let m=0;for(let i=Math.round(a*24000);i<Math.round(b*24000);i++) m=Math.max(m,Math.abs(d[i]));return m};
  const t0=c.currentTime+.6, a=[]; for(let i=0;i<6;i++) a.push(B.tone(bus,t0+i*1.0,300+i*50,.8));                      // six tones of 0.8 s, one a second
  await wait(20); a[1].src.stop(t0+1.3); a[2].out.disconnect(); a[3].src.stop(0);                                       // the second cut to 0.3 s; the third silenced and the fourth stopped before they begin
  while(c.currentTime<t0+4.3) await wait(20); a[4].src.stop(); while(c.currentTime<t0+5.3) await wait(20); a[5].out.disconnect(); // the last two while they sound
  while(c.currentTime<t0+6.2) await wait(20); const d=await take(t0,6);
  out.levels=[0,1,2,3,4,5].map(i=>[lvl(d,i+.05,i+.28),lvl(d,i+.62,i+.78)].map(x=>+x.toFixed(2))); out.ended=B.ended;
  const live=window.__couchBank?+__couchBank.take().split(',')[3]:0, t1=c.currentTime+.6, z=B.tone(bus,t1,440,0); while(c.currentTime<t1+1) await wait(20); z.src.stop(); while(c.currentTime<t1+1.5) await wait(20); // a drone, until it is told to stop
  const e=await take(t1,1.5); out.drone=[lvl(e,.1,.9),lvl(e,1.4,1.5)].map(x=>+x.toFixed(2)); out.droneLive=window.__couchBank?+__couchBank.take().split(',')[3]-live:0; return out;
};
// A sound for something that has just happened: heard at once, whether it is in memory or not, and whole when the turn that asked for it was a long one.
window.effects=async()=>{
  const {c,bus,take}=await studio(), B=band(c), out=[]; await wait(300);
  for(let k=0;k<3;k++){const t=c.currentTime;for(let i=0;i<3;i++) B.tone(bus,t+i*.2,500,.12);const q=performance.now();while(performance.now()-q<(k===2?250:0));await wait(k===0?2200:1300);const d=await take(t,1.2);const on=[];let was=false;for(let i=0;i<d.length;i+=24){let m=0;for(let j=i;j<i+24&&j<d.length;j++) m=Math.max(m,Math.abs(d[j]));const is=m>.05;if(is&&!was) on.push(Math.round(i/24));if(!is&&was) on.push(Math.round(i/24));was=is}out.push(on)}
  return {out,ended:B.ended,bank:window.__couchBank?__couchBank.take():''};
};
// Four of a kind for something that has just happened, 0.07 to 0.08 s apart, so somewhere in the middle of a computing step: how like it should be the first
// 50 ms of each are (1: the same). A pitch that is set as the sound begins, one that changes on the way, one that falls, and one wave that moves the other.
window.begins=async()=>{
  const {c,bus,take}=await studio(), out={}, E=(g,t,v)=>{g.gain.setValueAtTime(1e-4,t);g.gain.exponentialRampToValueAtTime(v,t+.002);g.gain.setValueAtTime(v,t+.05);g.gain.linearRampToValueAtTime(0,t+.055)}; await wait(300);
  const kinds={set:(c,to,t)=>{const o=c.createOscillator(),g=c.createGain();o.frequency.setValueAtTime(880,t);E(g,t,.5);o.connect(g).connect(to);o.start(t);o.stop(t+.06)},
    step:(c,to,t)=>{const o=c.createOscillator(),g=c.createGain();o.frequency.value=600;o.frequency.setValueAtTime(900,t+.025);E(g,t,.5);o.connect(g).connect(to);o.start(t);o.stop(t+.06)},
    fall:(c,to,t)=>{const o=c.createOscillator(),g=c.createGain();o.frequency.setValueAtTime(1600,t);o.frequency.exponentialRampToValueAtTime(200,t+.05);E(g,t,.5);o.connect(g).connect(to);o.start(t);o.stop(t+.06)},
    moved:(c,to,t)=>{const o=c.createOscillator(),g=c.createGain(),m=c.createOscillator(),k=c.createGain();o.frequency.value=700;m.frequency.value=1400;k.gain.setValueAtTime(1500,t);k.gain.exponentialRampToValueAtTime(50,t+.05);m.connect(k).connect(o.frequency);E(g,t,.5);o.connect(g).connect(to);m.start(t);o.start(t);m.stop(t+.06);o.stop(t+.06)}};
  for(const [name,f] of Object.entries(kinds)){
    const off=new OfflineAudioContext(1,1200,24000); f(off,off.destination,0); const ideal=(await off.startRendering()).getChannelData(0);
    const t=c.currentTime+.01, at=[0,.07,.15,.22]; at.forEach(x=>f(c,bus,t+x)); await wait(700); const d=await take(t,.5); let first=0; while(first<d.length&&Math.abs(d[first])<.01) first++;
    out[name]=at.map(x=>{let best=0;for(let l=-60;l<=60;l++){const s=first+Math.round(x*24000)+l;let a=0,b=0,q=0;for(let i=0;i<1200;i++){const u=ideal[i],v=d[s+i]||0;a+=u*v;b+=u*u;q+=v*v}best=Math.max(best,a/Math.sqrt(b*q+1e-12))}return +best.toFixed(3)});
  }
  return {out,live:window.__couchBank?+__couchBank.take().split(',')[3]:16};
};
// The page's thread is busy: one long wait that uses up most of what was planned, then a picture of 0.3 s after every look at the clock. How far on
// is the time each look is shown, and how long before its moment is the latest of the notes planned?
window.waits=async()=>{
  const {c,bus}=await studio(), B=band(c), t0=c.currentTime+.4, ahead=[]; let i=0, turn=0, soonest=9;
  await new Promise(done=>{const id=setInterval(()=>{
    const until=c.currentTime+.3, now=c.currentTime, busy=turn<40?0:turn===40?1200:300, q=performance.now(); if(turn>40) ahead.push(+(until-.3-now).toFixed(2));
    for(;t0+i*.2<until;i++){if(turn>20) soonest=Math.min(soonest,t0+i*.2-now);B.hat(bus,t0+i*.2,.5)}
    while(performance.now()-q<busy); if(++turn>48){clearInterval(id);done()}},50)});
  return {ahead,soonest:+soonest.toFixed(2)};
};
// The computing on the side fails: everything is heard as the page built it.
window.broken=async()=>{
  const real=OfflineAudioContext.prototype.startRendering; OfflineAudioContext.prototype.startRendering=()=>Promise.reject(new Error('no'));
  const {c,bus,take}=await studio(), B=band(c), t0=c.currentTime+.7; let i=0; await new Promise(done=>{const id=setInterval(()=>{if(i<8) {B.tone(bus,t0+i*.4,300+i*20,.25);i++} else {clearInterval(id);done()}},50)});
  while(c.currentTime<t0+3.4) await wait(20); const d=await take(t0,3.2); OfflineAudioContext.prototype.startRendering=real;
  return Array.from({length:8},(_,k)=>{let m=0;for(let j=Math.round((k*.4+.05)*24000);j<Math.round((k*.4+.2)*24000);j++) m=Math.max(m,Math.abs(d[j]));return +m.toFixed(2)});
};
</script>`;
(async () => {
  const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
  const run = async (what, script, step) => { const ctx = await browser.newContext(); if (step) await ctx.addInitScript(`window.STEP=${step}`); if (script) await ctx.addInitScript({ content: script }); const p = await ctx.newPage(), errors = []; p.on('pageerror', e => errors.push(String(e)));
    await p.route('**/*', r => r.fulfill({ contentType: 'text/html', body: PAGE })); await p.goto('https://game.test/'); const r = await p.evaluate(w => window[w](), what); if (script) r.take = await p.evaluate(TAKE); await ctx.close(); r.errors = errors; return r; };
  const [a, m] = await Promise.all([run('tune', null), run('tune', BANK)]);
  const rms = (x, i, n) => { let s = 0; for (let k = i; k < i + n; k++) s += x[k] * x[k]; return Math.sqrt(s / n); };
  let worst = 0, sum = 0, cnt = 0; for (let i = 0; i + 2400 <= a.out.length; i += 1200) { const u = rms(a.out, i, 2400), v = rms(m.out, i, 2400); if (u > .003) { const r = 20 * Math.log10(v / u); worst = Math.max(worst, Math.abs(r)); sum += r; cnt++; } }
  let d = 0, e = 0; for (let k = 0; k < a.out.length; k++) { const q = a.out[k] - m.out[k]; d += q * q; e += a.out[k] * a.out[k]; } const diff = 10 * Math.log10(d / e);
  const t = m.bank.split(',').map(Number);
  ok(e > 1 && worst < .5 && Math.abs(sum / cnt) < .1, `the tune from memory is as loud as the page made it: ${(sum / cnt).toFixed(2)} dB on average, ${worst.toFixed(2)} dB at most in any tenth of a second`);
  ok(diff < -15, `and the same, wave on wave (what differs is ${diff.toFixed(1)} dB below it)`);
  ok(m.n === a.n && m.ended === m.n && a.ended === a.n, `the page hears of every sound that it ended (${m.ended} of ${m.n})`);
  ok(t.length === 9 && t[0] === m.n && t[1] >= 15 && t[2] >= 5 && t[4] === 0 && t[8] === 1024, `asked, from memory, made, live, lost, KB, ms a lot, ms ahead, computed at a time: ${m.bank}`);
  ok(Math.max(...a.planned) <= .31 && Math.max(...m.planned) > 1.2 && t[7] > 1000, `planned well ahead: ${Math.max(...m.planned)} s instead of ${Math.max(...a.planned)} s`);
  ok(a.errors.length + m.errors.length === 0, `no errors in the page (${m.errors.join(' | ') || 'none'})`);
  const [h0, h1, f0, f1, k1, w0, w1] = await Promise.all([run('hands', null), run('hands', BANK), run('effects', null), run('effects', BANK), run('broken', BANK), run('waits', null), run('waits', BANK)]);
  ok(w1.ahead.length === 8 && Math.min(...w1.ahead) > 1.3 && w1.soonest > .3 && w0.soonest < 0, `after a wait of 1.2 s, and with pictures of 0.3 s from then on, still planned well ahead (${w1.ahead.join(' ')}), and no note late (${w1.soonest} s before its moment at the least; without the script ${w0.soonest})`);
  const heard = h => h.levels.map(([x, y]) => (x > .1 ? 'on' : 'off') + '-' + (y > .1 ? 'on' : 'off')).join(' ');
  ok(heard(h1) === heard(h0) && heard(h0) === 'on-on on-off off-off off-off on-off on-off', `stopped early, silenced or stopped before it is heard and while it is: as without the script (${heard(h1)})`);
  ok(h1.drone[0] > .15 && h1.drone[1] < .01 && h1.droneLive === 1, `a sound without an end is left to the page, and stops when told (${h1.drone.join(' then ')})`);
  const same = f1.out.every((l, i) => l.length === 6 && Math.abs((l[2] - l[0]) - 200) <= 3 && Math.abs((l[4] - l[0]) - 400) <= 3 && Math.abs((l[1] - l[0]) - 120) <= 4);
  ok(same && f1.out[0][0] < 80 && f1.out[1][0] < 80, `three beeps for something that just happened: at once and whole, new (${f1.out[0]}) and from memory (${f1.out[1]})`);
  ok(f1.out[2][0] >= 200 && f1.out[2][0] < 380, `asked for in a turn that then goes on for 250 ms: heard at its end, and whole (${f1.out[2]}; without the script ${f0.out[2]})`);
  const [b0, b1, b2] = await Promise.all([run('begins', null, 128), run('begins', null, 1024), run('begins', BANK)]); const least = b => Math.min(...Object.values(b.out).flat()), say = b => Object.entries(b.out).map(([k, v]) => `${k} ${v.join(' ')}`).join(', ');
  ok(least(b2) > .97 && b2.live === 16 && least(b1) < .8, `computed in large steps, every sound still begins in tune, wherever in a step (${say(b2)}; the browser by itself, large steps: ${say(b1)}; small ones: ${say(b0)})`);
  ok(k1.every(x => x > .15) && k1.errors.length === 0, `when computing on the side fails, everything is still heard (${k1.join(' ')})`);
  const once = await browser.newPage(); await once.route('**/*', r => r.fulfill({ contentType: 'text/html', body: '<p>x' })); await once.goto('https://game.test/'); ok(await once.evaluate(s => { (0, eval)(s); const c = AudioNode.prototype.connect; (0, eval)(s); return c === AudioNode.prototype.connect && typeof __couchBank.take === 'function'; }, BANK), 'run twice it is there once');
  await browser.close(); console.log(bad ? `\n${bad} FAILED` : '\nall passed'); process.exit(bad ? 1 : 0);
})().catch(e => { console.log('ERR', e); process.exit(1); });
