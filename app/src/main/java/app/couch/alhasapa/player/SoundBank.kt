package app.couch.alhasapa.player

import java.util.Locale

/**
 * Sounds from memory (2.3.1), for a page that makes its music by itself and is more than a TV box can keep up with: on a TV only, and only
 * for a site whose profile says so ([app.couch.alhasapa.display.DisplayProfile.tvLightSound]). Wonderhop is the one. With 2.3.0 it was
 * heard on the box at last, "but it stutters badly".
 *
 * What was found: every note there is built, as it is heard, out of up to a dozen oscillators, filters and envelopes, up to forty notes
 * are heard at once, and all of it has to be computed within the moment it is needed. And the page plans its music only 0.3 seconds
 * ahead, from the same thread that draws its world: whenever that is busy for longer, the notes come late, on top of each other.
 *
 * But the same notes come back all the time. So:
 *  - Whatever the page builds in one go is looked at when that turn of its code ends. What hangs together, starts, stops and goes to one
 *    place is one sound, and its parts and their timing are its name. The first time it is computed on the side, by the browser itself and
 *    exactly as the page built it, where nothing waits for it; from then on it is played from memory, as one ready piece instead of a dozen
 *    live ones. A sound needed at once that is not there yet is made as the page built it, and so is anything of another shape (a drone
 *    that goes on until it is told to stop).
 *  - The music is planned a second and a half ahead. The page's own planner does that: when it looks at the sound's clock to see how far to
 *    plan, it is shown a time a little further on. Every other look at the clock sees the time as it is.
 *
 * With the sound's thread slowed twenty-five times, 2.3.0 was silent for 12 seconds of a journey, and this not at all; with the page's
 * thread fifteen times slower no note came late. Played from memory the music is as loud as before within a tenth of a decibel.
 *
 * The page is told what it would have been told (each part has ended), can stop or silence a sound as before, and after a few failures all
 * is left to it again. The sounds stay in the page's own memory (16 MB at most) and are gone with it. [TAKE] counts, for the report.
 */
object SoundBank {
    /** The numbers so far, as one line (see [parse]); empty when the script is not there. */
    const val TAKE = "(function(){try{return window.__couchBank?window.__couchBank.take():''}catch(e){return ''}})()"

    /**
     * Sounds the page asked for; how many of them came from memory, how many were made as the page built them (needed at once, or of
     * another shape) and how many came too late to be heard; sounds computed on the side; what is kept; how long a lot of them took, how
     * far ahead the music is planned, and how much of it the browser computes at a time (see [SoundScript.LIGHT_STEP]).
     */
    data class Reading(
        val asked: Int, val fromMemory: Int, val made: Int, val live: Int, val lost: Int, val keptKb: Int, val lotMs: Int, val aheadMs: Int,
        val step: Int,
    )

    /** "\"498,300,182,76,1,14805,53,1500,1024\"" (as evaluateJavascript returns it), or null. */
    fun parse(raw: String?): Reading? {
        val n = raw?.trim('"')?.split(',')?.map { it.trim().toIntOrNull() ?: return null }?.takeIf { it.size == 9 } ?: return null
        if (n.any { it < 0 }) return null
        return Reading(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8])
    }

    /** One line for the report, or null when the page made no sound. */
    fun line(r: Reading, host: String): String? {
        if (r.asked + r.live == 0) return null
        return "sound on $host: ${r.asked} sounds asked for, ${r.fromMemory} already in memory, ${r.live} made live, ${r.lost} lost; " +
            "${r.made} computed on the side (${r.lotMs} ms a lot), ${String.format(Locale.US, "%.1f", r.keptKb / 1024.0)} MB kept; " +
            "music planned ${String.format(Locale.US, "%.1f", r.aheadMs / 1000.0)} s ahead, computed ${r.step} at a time"
    }

    /** Runs at document start, right after [SoundScript] (it plays into what that one made of the speakers and the echo). Once. */
    internal const val SCRIPT = """
(function(){
  if(window.__couchBank) return;
  var B=window.BaseAudioContext&&BaseAudioContext.prototype, N=window.AudioNode&&AudioNode.prototype, A=window.AudioParam&&AudioParam.prototype,
    P1=window.AudioScheduledSourceNode&&AudioScheduledSourceNode.prototype, P2=window.AudioBufferSourceNode&&AudioBufferSourceNode.prototype,
    O=window.OscillatorNode&&OscillatorNode.prototype, D=Object.getOwnPropertyDescriptor;
  if(!B||!N||!A||!P1||!P2||!O||typeof OfflineAudioContext!=='function'||typeof WeakMap!=='function') return;
  var VAL=D(A,'value'), NOW=D(B,'currentTime'); if(!VAL||!VAL.set||!NOW||!Object.prototype.hasOwnProperty.call(P2,'start')) return;
  // LONGEST: a sound longer than this is left to the page. QUIET: its end is cut where it falls below this share of its loudest. ROOM: bytes kept.
  // SOON: needed sooner than this and not in memory, it is made as the page built it. AHEAD: how far ahead the music is planned.
  var LONGEST=14, QUIET=.004, ROOM=16e6, SOON=.35, AHEAD=1.5, off=0;
  var S={asked:0,hits:0,made:0,live:0,lost:0,bytes:0,ms:0,batches:0,ahead:0,step:0,why:{}}; try{Object.defineProperty(window,'__couchBank',{value:S})}catch(e){window.__couchBank=S}
  S.take=function(){return [S.asked,S.hits,S.made,S.live,S.lost,Math.round(S.bytes/1024),S.batches?Math.round(S.ms/S.batches):0,Math.round(S.ahead*1000),S.step].join(',')};
  var KINDS={Gain:['gain'],Oscillator:['frequency','detune'],BiquadFilter:['frequency','Q','gain','detune'],BufferSource:['playbackRate','detune']};
  var make={}, con=N.connect, dis=N.disconnect, parts=new WeakMap(), knobs=new WeakMap(), marks=new WeakMap(), mark=0, open=null, tick=null;
  var bank=new Map(), work=[], busy=0, timer=0;   // what a sound is made of → the sound in memory, or those who wait for it
  function now(c){return NOW.get.call(c)}
  function id(o){var i=marks.get(o);if(!i){i=++mark;marks.set(o,i)}return i}

  // 1. What the page builds in one go (one turn of its code) is noted, and nothing of it reaches the speakers yet.
  Object.keys(KINDS).forEach(function(k){
    var f=make[k]=B['create'+k];
    B['create'+k]=function(){
      var n=f.apply(this,arguments); if(off>3||this instanceof OfflineAudioContext||this.state==='closed') return n;
      if(open&&open.ctx!==this) close(); if(!open){open={ctx:this,all:[]};Promise.resolve().then(close)}
      var p={n:n,k:k,o:open,ops:[],to:[],go:null,end:null,wave:null,wait:true,own:false,up:null,by:null,mem:false,out:false,one:false,told:false,cut:-1,gate:null,music:tick!==null&&tick.on&&!tick.page}; p.up=p;
      open.all.push(p); parts.set(n,p); KINDS[k].forEach(function(x){knobs.set(n[x],{p:p,x:x})}); return n;
    };
  });
  // Where the time stands among what is given (none for a curve: such a sound is left to the page).
  var WHEN={setValueAtTime:1,linearRampToValueAtTime:1,exponentialRampToValueAtTime:1,setTargetAtTime:1,cancelScheduledValues:0,cancelAndHoldAtTime:0,setValueCurveAtTime:-1};
  Object.keys(WHEN).forEach(function(m){var f=A[m]; if(typeof f!=='function') return;
    A[m]=function(){var k=knobs.get(this);if(k!==undefined&&k.p.wait){k.p.ops.push([k.x,f,[].slice.call(arguments),m]);return this} return f.apply(this,arguments)}});
  Object.defineProperty(A,'value',{configurable:true,enumerable:VAL.enumerable,get:VAL.get,set:function(v){var k=knobs.get(this);if(k!==undefined&&k.p.wait) k.p.ops.push([k.x,null,[v],'value']);VAL.set.call(this,v)}});
  var wave=O.setPeriodicWave; O.setPeriodicWave=function(w){var p=parts.get(this);if(p) p.wave=w;return wave.apply(this,arguments)};
  N.connect=function(d){
    var p=parts.get(this), node=d instanceof AudioNode, k, q;
    if(p!==undefined&&p.wait){p.to.push({a:[].slice.call(arguments),q:null,x:null});return node?d:undefined}
    q=node?parts.get(d):(k=knobs.get(d))&&k.p; if(q&&q.wait) q.own=true;
    if(p!==undefined&&p.gate){con.apply(p.gate,arguments);return node?d:undefined}
    return con.apply(this,arguments);
  };
  // (What is played from memory was never connected as the page built it. Whoever takes it apart before its end wants it silent.)
  N.disconnect=function(){
    var p=parts.get(this); if(p!==undefined){if(p.wait){p.own=true;close()} if(p.mem){if((p.out||p.one)&&!p.told){p.cut=0;if(p.by) quiet(p.by)}return} if(p.gate) return dis.apply(p.gate,arguments)}
    return dis.apply(this,arguments);
  };
  var start1=P1.start, stop1=P1.stop, start2=P2.start;
  function starter(f){return function(){var p=parts.get(this);if(p!==undefined&&p.wait&&!p.go){p.go=[].slice.call(arguments);return}return f.apply(this,arguments)}}
  P1.start=starter(start1); P2.start=starter(start2);
  P1.stop=function(w){
    var p=parts.get(this); if(p!==undefined){if(p.wait&&p.go){p.end=[].slice.call(arguments);return} if(p.mem){p.cut=w===undefined?0:+w;if(p.by) quiet(p.by,p.cut);return}}
    return stop1.apply(this,arguments);
  };

  function quiet(b,w){try{stop1.call(b,w||0)}catch(e){}}

  // 2. At the end of that turn: whatever hangs together is one sound. One that starts, stops and goes to one place is played from memory;
  // anything else is handed over as the page built it.
  function top(p){while(p.up!==p) p=p.up=p.up.up;return p}
  function why(w){S.why[w]=(S.why[w]||0)+1;return null}
  function close(){
    var o=open; if(!o) return; open=null; var all=o.all, groups=new Map(), list=[], rest=[], t=now(o.ctx), first=1/0;
    all.forEach(function(p){p.wait=false});
    all.forEach(function(p){p.to.forEach(function(l){var d=l.a[0],k=d instanceof AudioNode?null:knobs.get(d),q=k?k.p:parts.get(d);if(q&&q.o===o){l.q=q;l.x=k?k.x:null;top(p).up=top(q)}})});
    all.forEach(function(p){var g=groups.get(top(p));if(!g) groups.set(top(p),g=[]);p.i=g.length;g.push(p);p.o=null});
    groups.forEach(function(g){var s=null;try{s=shape(g,o.ctx,t)}catch(e){why('error')} if(s) list.push(s); else rest.push(g)});
    // Sounds for something that just happened are planned for "now", and the turn that asked for them may have been a long one: all of them
    // move by the same bit, so none loses its beginning. (The music's notes are planned well ahead.) The clock goes by a whole buffer at a
    // time, so it is looked at again as late as can be, and what is needed first is seen to first. With large steps the first of them begins
    // together with one (see asBuilt).
    list.sort(function(a,b){return a.t0-b.t0}); t=now(o.ctx); S.step=o.ctx.renderQuantumSize||128;
    list.forEach(function(s){if(!s.music&&s.t0<first) first=s.t0}); var by=Math.max(0,t+.005-first), q=S.step/o.ctx.sampleRate;
    if(q>.01&&first+by-t<SOON) by=Math.ceil((first+by)/q-1e-6)*q-first; if(by>0) list.forEach(function(s){if(!s.music) s.by=by});
    if(list.length) serve(o.ctx,list,t); rest.forEach(function(g){asBuilt(g,0)});
  }
  function later(o,by){var w=WHEN[o[3]], v=o[2]; if(!by||!(w>=0)) return v; v=v.slice(); v[w]+=by; return v}
  // A sound that begins in the middle of a large computing step would be out of tune until the next one: the browser reads where its pitch
  // goes from the step's beginning on. So its first pitch is there from the start; and one whose pitch moves begins some whole waves
  // earlier, in the step before, behind a gate that opens in time. Says when it is to begin.
  function begin(p,g,a){
    var c=p.n.context, r=c.sampleRate, q=(c.renderQuantumSize||128)/r, k=0, f=0, into=a-Math.floor(a/q+1e-6)*q, s, v;
    if(q<.01||!(a>0)||into*r<1) return a;
    p.ops.forEach(function(o){if(o[0]!=='frequency'||!o[1]) return; if(k===0&&f===0&&o[3]==='setValueAtTime'&&o[2][1]<=+p.go[0]+.002) f=+o[2][0]; else k++});
    if(f>0) VAL.set.call(p.n.frequency,f); else f=VAL.get.call(p.n.frequency);
    if(k===0&&!g.some(function(m){return m.to.some(function(l){return l.q===p&&l.x})})) return a;
    s=a-Math.ceil((into+1/r)*f)/f; if(!(s>now(c)+.002)) return a;
    v=p.gate=make.Gain.call(c); VAL.set.call(v.gain,0); A.setValueAtTime.call(v.gain,1,a); con.call(p.n,v); return s;
  }
  function asBuilt(g,by){
    var src=0; g.forEach(function(p){
      if(p.go){src++; p.at=p.go.length?+p.go[0]+by:0}
      if(p.ops.some(function(o){return o[1]})) p.ops.forEach(function(o){try{if(o[1]) o[1].apply(p.n[o[0]],later(o,by));else VAL.set.call(p.n[o[0]],o[2][0])}catch(e){}});
      if(p.go&&p.k==='Oscillator') try{p.at=begin(p,g,p.at)}catch(e){}
      p.to.forEach(function(l){try{con.apply(p.gate||p.n,l.a)}catch(e){}});
    });
    g.forEach(function(p){if(p.go){var v=p.go.slice();if(v.length) v[0]=p.at;(p.k==='BufferSource'?start2:start1).apply(p.n,v);if(p.end) stop1.apply(p.n,p.end.length?[+p.end[0]+by]:p.end)}});
    if(src) S.live++;
  }
  // Its name says all that can be heard of it. Differences nobody hears (a tenth of a semitone, a little louder, where in the noise it begins) are left out.
  function pitch(v){v=Math.abs(v);return v>=30?'p'+Math.round(60*Math.log2(v/440)):'s'+Math.round(v/4)}
  function size(v,f){return Math.round(Math.log2(Math.abs(v)+.002)*f)}
  function shape(g,ctx,t){
    var t0=1/0, t1=0, dest=null, ends=[], src=false, top=0, name=[], bad=false;
    g.forEach(function(p){
      if(p.own) bad=true;
      if(p.go){var a=p.go.length?+p.go[0]:t, b=p.end?(p.end.length?+p.end[0]:t):1/0; if(p.k==='BufferSource'&&p.go[2]!==undefined) b=Math.min(b,a+ +p.go[2]); p.a=a;p.b=b;src=true;if(a<t0)t0=a;if(b>t1)t1=b}
      p.to.forEach(function(l){if(l.q) return; if(!(l.a[0] instanceof AudioNode)||l.a.length>1||(dest&&dest!==l.a[0])) bad=true; dest=l.a[0]; ends.push(p); p.out=true});
    });
    if(!src) return null; if(bad||!dest) return why('shape'); if(!(t1>t0)||t1-t0>LONGEST) return why('length');
    var from=g.filter(function(p){return p.go}); if(from.length===1) from[0].one=true;
    var one=ends.length===1&&ends[0].k==='Gain'?ends[0]:null;
    if(one) one.ops.forEach(function(o){if(WHEN[o[3]]!==0) top=Math.max(top,Math.abs(o[2][0]))}); if(!(top>0)) top=1;
    g.forEach(function(p){
      var n=p.n; name.push(p.k.slice(0,2));
      if(p.k==='Oscillator') name.push(p.wave?'w'+id(p.wave):n.type); else if(p.k==='BiquadFilter') name.push(n.type);
      else if(p.k==='BufferSource'){if(!n.buffer||n.buffer.numberOfChannels!==1||n.buffer.sampleRate!==ctx.sampleRate) bad=true; else name.push(id(n.buffer),n.loop?1:0,n.loopStart,n.loopEnd,n.loop||!p.go?'':Math.round((p.go[1]||0)*100))}
      if(p.go) name.push(Math.round((p.a-t0)*200),Math.round((p.b-t0)*100));
      p.ops.forEach(function(o){
        var m=o[3], v=o[2][0], x=o[0], w=WHEN[m]; if(w<0) bad=true; name.push(x[0]+m[0]+m[3]);
        if(w!==0) name.push(x==='frequency'?pitch(v):x==='detune'?Math.round(v/50):x==='gain'&&p.k==='Gain'?(p===one?size(v/top,4):size(v,2)):Math.round(v*20));
        if(w>=0) name.push(Math.round((o[2][w]-t0)*100)); if(m==='setTargetAtTime') name.push(size(o[2][2],4));
      });
      p.to.forEach(function(l){name.push(l.q?'>'+l.q.i+(l.x||''):'>')});
    });
    if(bad) return why('parts');
    return {g:g,name:name.join(' '),t0:t0,len:t1-t0,dest:dest,top:top,ctx:ctx,by:0,music:g[0].music};
  }

  // 3. From memory; what is not there yet is computed on the side and kept: many at a time, what is needed first goes first, and one lot
  // after the other, so the page and the picture keep the rest of the box.
  function serve(ctx,list,t){
    list.forEach(function(s){
      S.asked++; var e=bank.get(s.name), at=s.t0+s.by, soon=at-t<SOON;
      if(e&&e.b){S.hits++;bank.delete(s.name);bank.set(s.name,e);play(s,e);return}
      // Too soon to wait for: this time as the page built it. (A short one is likely to be back in a moment, a long one is made when it is quiet.)
      if(soon) asBuilt(s.g,s.by); else s.g.forEach(function(p){p.mem=true});
      if(e){if(!soon){e.wait.push(s);if(at<e.at) e.at=at} return}
      e={b:null,name:s.name,wait:soon?[]:[s],s:s,at:soon&&s.len>.2?1/0:at}; bank.set(s.name,e); work.push(e);
    });
    pump(ctx);
  }
  function pump(ctx){
    var now=work.filter(function(e){return e.at<1/0}), n=now.length, most;
    if(!n){if(work.length&&!timer) timer=setTimeout(function(){timer=0;work.forEach(function(e){if(e.at===1/0) e.at=1e12});pump(ctx)},1200);return}
    if(busy>=(n>40?2:1)) return;
    now.sort(function(a,b){return a.at-b.at}); most=Math.max(2,now[0].s.len*1.5);
    now=now.filter(function(e){return e.s.len<=most}).slice(0,16); work=work.filter(function(e){return now.indexOf(e)<0}); busy++; render(ctx,now); if(n>40) pump(ctx);
  }
  function render(ctx,list){
    var rate=ctx.sampleRate, len=0, t=performance.now(); list.forEach(function(e){len=Math.max(len,e.s.len)});
    try{
      var o=new OfflineAudioContext({numberOfChannels:list.length,length:Math.ceil(len*rate)+64,sampleRate:rate,renderSizeHint:512}), m=new ChannelMergerNode(o,{numberOfInputs:list.length});
      con.call(m,o.destination); list.forEach(function(e,i){again(o,e.s,m,i);e.s={len:e.s.len,top:e.s.top}});
      o.startRendering().then(function(b){list.forEach(function(e,i){keep(e,b.getChannelData(i),rate)});S.batches++;S.ms+=performance.now()-t}).catch(function(){fail(list)}).then(function(){busy--;pump(ctx)});
    }catch(e){busy--;fail(list);if(off<=3) pump(ctx)}
  }
  // Something went wrong: those who wait get their sound as the page built it, and after a few such times all are left to the page.
  function fail(list){
    off++; why('failed'); if(off>3){list=list.concat(work);work=[]}
    list.forEach(function(e){if(e.b) return;bank.delete(e.name);e.wait.splice(0).forEach(function(s){
      if(s.t0+s.by>now(s.ctx)&&s.g[0].cut<0){s.g.forEach(function(p){p.mem=false});asBuilt(s.g,s.by)} else over(s)})});
  }
  function again(o,s,m,i){
    var made=s.g.map(function(p){
      var n=make[p.k].call(o);
      if(p.k==='Oscillator'){if(p.wave) wave.call(n,p.wave);else n.type=p.n.type} else if(p.k==='BiquadFilter') n.type=p.n.type;
      else if(p.k==='BufferSource'){n.buffer=p.n.buffer;n.loop=p.n.loop;n.loopStart=p.n.loopStart;n.loopEnd=p.n.loopEnd}
      p.ops.forEach(function(q){var k=n[q[0]], w=WHEN[q[3]], v; if(!q[1]){VAL.set.call(k,q[2][0]);return} v=q[2].slice(); v[w]=Math.max(0,v[w]-s.t0); q[1].apply(k,v)});
      return n;
    });
    s.g.forEach(function(p,j){
      p.to.forEach(function(l){if(!l.q) con.call(made[j],m,0,i); else con.apply(made[j],[l.x?made[l.q.i][l.x]:made[l.q.i]].concat(l.a.slice(1)))});
      if(p.go){var v=p.go.slice();v[0]=p.a-s.t0;(p.k==='BufferSource'?start2:start1).apply(made[j],v);stop1.call(made[j],p.b-s.t0)}
    });
  }
  // How loud it gets is seen from every seventh value; its end is looked for from behind, a piece at a time.
  function keep(e,d,rate){
    var n=Math.min(d.length,Math.ceil(e.s.len*rate)), i, x, most=0; for(i=0;i<n;i+=7){x=d[i];if(x<0)x=-x;if(x>most)most=x}
    var floor=most*QUIET; for(;n>64;n-=64){for(i=n-64;i<n;i+=3){x=d[i];if(x>floor||x<-floor) break} if(i<n) break}
    var r=new AudioBuffer({length:Math.max(1,n),numberOfChannels:1,sampleRate:rate}); if(most>0) r.copyToChannel(d.subarray(0,n),0);
    e.b=r; e.top=e.s.top; e.s=null; S.made++; S.bytes+=n*4; e.wait.splice(0).forEach(function(s){play(s,e)});
    if(S.bytes>ROOM) bank.forEach(function(v,k){if(S.bytes>ROOM*.75&&v.b&&v!==e){S.bytes-=v.b.length*4;bank.delete(k)}});
  }
  // The page hears that each of its parts has ended. A page may count what it has sounding, and drop notes when that is too much: what was
  // planned earlier than it knows also ends for it that much earlier.
  function over(s){if(s.told) return;s.told=true;s.g.forEach(function(p){p.told=true});s.g.forEach(function(p){if(p.go) try{p.n.dispatchEvent(new Event('ended'))}catch(x){}})}
  function tell(){var i,s;for(i=heard.length-1;i>=0;i--){s=heard[i];if(s.told||now(s.ctx)>=s.end){heard.splice(i,1);over(s)}}}
  function play(s,e){
    var c=s.ctx, at=s.t0+s.by, late=now(c)+.003-at, g=s.top/e.top, b, v=null;
    if(!(late>0)) late=0; else if(s.len<.3&&late<.25){at+=late;late=0} // a short one whole, a moment later
    var cut=-1; s.g.forEach(function(p){p.mem=true;if(p.cut>=0&&(cut<0||p.cut<cut)) cut=p.cut}); if(cut>=0&&cut<=at){setTimeout(function(){over(s)},0);return}
    if(late>.12&&s.len<3||late>s.len*.5){S.lost++;setTimeout(function(){over(s)},0);return}
    b=new AudioBufferSourceNode(c,{buffer:e.b});
    if(late>0||Math.abs(g-1)>.02){v=new GainNode(c,{gain:late>0?0:g});if(late>0){A.setValueAtTime.call(v.gain,0,at+late);A.linearRampToValueAtTime.call(v.gain,g,at+late+.02)}con.call(b,v);con.call(v,s.dest)} else con.call(b,s.dest);
    b.onended=function(){dis.call(b);if(v) dis.call(v);over(s)}; if(S.ahead>.3&&at-now(c)>.35){s.end=at+e.b.duration-S.ahead;heard.push(s)} s.g.forEach(function(p){p.by=b}); start2.call(b,Math.round((at+late)*c.sampleRate)/c.sampleRate,late); if(cut>=0) quiet(b,cut);
  }

  // 4. A page that plans its music from a fast clock of its own looks at the sound's time first and plans a little beyond it. That first look
  // sees a time further on, so the notes are planned well ahead, however long the page is then busy with something else. Every other look sees the time as it is.
  // How far on grows by a quarter of a second with every look, and stays: after a long wait the next look makes up for all of it. (While the
  // pictures take the page longer than that, looks are rare, and what one wait had used up was never won back before the next.)
  var set=window.setInterval, lead=new WeakMap(), heard=[];
  Object.defineProperty(B,'currentTime',{configurable:true,enumerable:NOW.enumerable,get:function(){
    var t=NOW.get.call(this), k=tick, a; if(k===null||this instanceof OfflineAudioContext) return t;
    if(k.read){k.page=true;return t} k.read=true; if(!k.on||off>3) return t;
    a=Math.min(AHEAD,(lead.get(this)||0)+.25); lead.set(this,a); S.ahead=a; return t+a}});
  window.setInterval=function(f,ms){
    if(typeof f!=='function'||!(ms>=10&&ms<=60)) return set.apply(window,arguments);
    var k={runs:0,reads:0,on:false,read:false,page:false}, a=[].slice.call(arguments); a[0]=function(){
      var was=tick; tick=k; k.read=k.page=false;
      try{return f.apply(this,arguments)}finally{tick=was;k.runs++;if(k.read)k.reads++;k.on=k.reads>=8&&k.reads>k.runs*.5;if(heard.length) tell()}
    }; return set.apply(window,a);
  };
})();
"""
}
