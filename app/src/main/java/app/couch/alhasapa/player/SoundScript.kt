package app.couch.alhasapa.player

/**
 * Sound on the TV (1.9.4). Dialed's sound game was choppy on the TV box and could not be played; the same was to be expected of every
 * game whose sound the page makes itself (Bandle, Originle, Songless).
 *
 * What was found: such a page asks the browser for an "audio context" and gets, unless it says otherwise, the setting for the shortest
 * delay ("interactive"): the sound is made in small pieces at the last moment and handed to the box's low-delay output. Dialed's page
 * also keeps its main thread busy all the time with its moving picture (measured: a few frames a second at a sixth of a desktop's
 * speed). A phone or a desktop keeps up with that. A TV box does not always, and every piece that comes late is a gap in the sound.
 * A page's `<audio>` and `<video>` do not have this problem: the browser plays those with a longer buffer of its own.
 *
 * So, on a TV only, a page that does not ask for a longer buffer itself gets one, in one of two ways (see [Mode]); which one a site
 * gets is decided by what was measured there ([SoundPolicy]). The cost is a delay of a fraction of a second between the page deciding
 * to make a sound and the sound: nothing for listening games, and a TV adds as much by itself.
 *
 * A site can also be given a lighter sound (2.3, `light`), for a page whose live-made sound is more than the box's sound thread can
 * compute in time. That is Wonderhop: its music runs through a computed echo of 3.2 seconds, and the whole took about a seventh of a
 * desktop's core, so more than all of one of the box's, and sound that is never ready in time is not heard at all. Two things change,
 * and only for a site whose profile names it ([app.couch.alhasapa.display.DisplayProfile.tvLightSound]): the sound is computed at half
 * the rate (24 kHz: everything up to 12 kHz is there, more than a TV's speakers make of such music), and an echo longer than
 * [ECHO_S] is cut to that, faded out and given one channel. The same notes, instruments and loudness, for less than a third of the work.
 * (Measured with the sound's thread slowed: today's gaps began at six times slower than a desktop and at eight nothing was heard; the
 * lighter one had none at fourteen.) Such a page can also be played louder (`lift`): Wonderhop makes its music very quiet.
 *
 * On the box itself that was heard, but stuttered (2.3.1): so such a page now also gets the longest buffer from the start, plays its notes
 * from memory ([SoundBank], which runs right after this one), and has the rest computed [LIGHT_STEP] values at a time instead of 128, which
 * is a quarter less work (a browser that does not know this wish leaves it at 128). And if the browser still counts [DRY_AFTER] gaps
 * within ten seconds, the echo, the dearest thing left, is taken out for as long as the page is open: drier music rather than broken music.
 *
 * The script also counts, for the report: what the page's sound engine was given, how long it ran, how many gaps the browser counted
 * (`playbackStats`, where the browser has it), and for `<audio>` and `<video>` how often they stopped to wait for data and how many
 * video frames were dropped. Numbers only; nothing of what the page shows, plays or holds.
 */
object SoundScript {
    enum class Mode(val id: String) {
        /** The browser's own setting for playing music: its robust output, the one `<audio>` uses. The first choice. */
        PLAYBACK("playback"),

        /** The longest buffer the browser gives a page (about a fifth of a second), for a site where gaps were still counted. */
        LONG("long"),

        /** The page's own choice, untouched (only counted). */
        PAGE("page");

        companion object {
            fun of(id: String?): Mode? = entries.firstOrNull { it.id == id }
        }
    }

    /** The rate of a lighter sound, in samples a second, and the longest computed echo it keeps, in seconds. */
    const val LIGHT_RATE = 24_000
    const val ECHO_S = 0.8

    /** How much of a lighter sound is computed at a time (a power of two; the browser's own is 128). [SoundBank] sees to what begins in the middle of such a step. */
    const val LIGHT_STEP = 1024

    /** So many new gaps within ten seconds, on a page with the lighter sound, and its echo goes. */
    const val DRY_AFTER = 4

    /** Runs at document start, before the page's own scripts (so the page's first audio context is already the mended one). */
    fun build(mode: Mode, light: Boolean = false, lift: Double = 1.0): String =
        SOURCE.replace("__MODE__", mode.id).replace("__RATE__", if (light) "$LIGHT_RATE" else "0").replace("__STEP__", if (light) "$LIGHT_STEP" else "0")
            .replace("__ECHO__", if (light) "$ECHO_S" else "0").replace("__DRY__", "$DRY_AFTER").replace("__LIFT__", "$lift") +
            (if (light) SoundBank.SCRIPT else "")

    /** The numbers so far, as one line of comma-separated fields (see [SoundProbe.parse]); empty when the script is not there. */
    const val TAKE = "(function(){try{return window.__couchSound?window.__couchSound.take():''}catch(e){return ''}})()"

    private val SOURCE = """
(function(){
  if(window.__couchSound) return;
  var MODE='__MODE__', RATE=__RATE__, STEP=__STEP__, ECHO=__ECHO__, LIFT=__LIFT__;
  var S={mode:MODE,ctx:[],media:[],waits:0,stalls:0,dry:0};
  try{Object.defineProperty(window,'__couchSound',{value:S})}catch(e){window.__couchSound=S}
  var Real=window.AudioContext||window.webkitAudioContext;
  if(Real){
    var HINT=MODE==='long'?0.2:(MODE==='playback'?'playback':null);
    if(STEP>0) try{new OfflineAudioContext({numberOfChannels:1,length:1,sampleRate:RATE,renderSizeHint:STEP})}catch(e){STEP=0}
    // A page that asks for a buffer at least as long as ours keeps its own wish.
    var keeps=function(h){
      if(HINT===null) return true;
      if(typeof h==='number') return h>=(MODE==='long'?0.2:0.1);
      return h==='playback'&&MODE==='playback';
    };
    var pick=function(o){
      if(o!==undefined&&o!==null&&typeof o!=='object') return o;
      var hint=!keeps(o?o.latencyHint:undefined), rate=RATE>0&&!(o&&o.sampleRate!==undefined), step=STEP>0&&!(o&&o.renderSizeHint!==undefined);
      if(!hint&&!rate&&!step) return o;
      var p={}; if(o) for(var k in o) p[k]=o[k];
      if(hint) p.latencyHint=HINT;
      if(rate) p.sampleRate=RATE;
      if(step) p.renderSizeHint=STEP;
      return p;
    };
    var note=function(c){if(S.ctx.length<8) S.ctx.push(c)};
    try{
      var Couch=class extends Real{constructor(o){var p=o;try{p=pick(o)}catch(e){}super(p);try{note(this)}catch(e){}}};
      try{Object.defineProperty(Couch,'name',{value:'AudioContext'})}catch(e){}
      if(window.AudioContext) window.AudioContext=Couch;
      if(window.webkitAudioContext) window.webkitAudioContext=Couch;
    }catch(e){}
  }
  // A lighter sound: a computed echo ("convolver") costs by its length and its channels, so a long one is cut, faded out and given one
  // channel. The page still sees the one it gave. And should gaps still be counted, all echoes go.
  if(ECHO>0&&window.ConvolverNode){
    try{
      var echo=Object.getOwnPropertyDescriptor(ConvolverNode.prototype,'buffer'), given=new WeakMap(), echoes=[], gaps=[];
      var shorter=function(b){
        if(!b||!(b.duration>ECHO)) return b;
        var n=Math.round(ECHO*b.sampleRate), r=new AudioBuffer({length:n,numberOfChannels:1,sampleRate:b.sampleRate}), d=new Float32Array(n);
        b.copyFromChannel(d,0); for(var i=0;i<n;i++){var g=1-i/n; d[i]*=g*g}
        r.copyToChannel(d,0); return r;
      };
      Object.defineProperty(ConvolverNode.prototype,'buffer',{configurable:true,enumerable:echo.enumerable,
        get:function(){return given.has(this)?given.get(this):echo.get.call(this)},
        set:function(b){
          var s=b; try{if(!(this.context instanceof OfflineAudioContext)){s=S.dry?null:shorter(b);if(echoes.indexOf(this)<0&&echoes.length<8) echoes.push(this)}}catch(e){}
          echo.set.call(this,s); if(s!==b) given.set(this,b); else given.delete(this)}});
      var look=setInterval(function(){
        var n=0; S.ctx.forEach(function(c){try{n+=c.playbackStats.underrunEvents}catch(e){}}); gaps.push(n); if(gaps.length>6) gaps.shift();
        if(!(n-gaps[0]>=__DRY__)) return;
        clearInterval(look); S.dry=1; echoes.forEach(function(c){var b=c.buffer; if(b){echo.set.call(c,null);given.set(c,b)}});
      },2000);
    }catch(e){}
  }
  // Louder: what the page sends to the speakers goes through one step first, so many times louder and rounded off well before the most a
  // speaker can take, instead of cut there. The page still sees the speakers it always had.
  if(LIFT>1&&window.WaveShaperNode){
    try{
      var con=AudioNode.prototype.connect, dis=AudioNode.prototype.disconnect, steps=new WeakMap(), curve=null;
      var step=function(c){
        var w=steps.get(c); if(w) return w;
        if(!curve){
          var n=4097, m=(n-1)/2, T=.6; curve=new Float32Array(n);
          for(var i=0;i<n;i++){var x=(i-m)/m*LIFT, a=Math.abs(x); curve[i]=a<=T?x:(x<0?-1:1)*(T+(1-T)*(1-Math.exp(-(a-T)/(1-T))))}
        }
        w=c.createWaveShaper(); w.curve=curve; con.call(w,c.destination); steps.set(c,w); return w;
      };
      var via=function(args){var a=[].slice.call(args); a[0]=step(a[0].context); return a};
      var speakers=function(d){return d instanceof AudioDestinationNode&&!(d.context instanceof OfflineAudioContext)};
      AudioNode.prototype.connect=function(d){if(!speakers(d)||d.context!==this.context) return con.apply(this,arguments); con.apply(this,via(arguments)); return d};
      AudioNode.prototype.disconnect=function(d){return speakers(d)&&steps.has(d.context)?dis.apply(this,via(arguments)):dis.apply(this,arguments)};
    }catch(e){}
  }
  // <audio> and <video>: how often they stopped to wait for data once they were playing.
  var seen=typeof WeakSet==='function'?new WeakSet():null;
  var track=function(el){
    try{
      if(!seen||seen.has(el)) return; seen.add(el);
      if(S.media.length>=16) S.media.shift();
      S.media.push(el);
      el.addEventListener('waiting',function(){if(el.currentTime>0.3&&!el.seeking) S.waits++});
      el.addEventListener('stalled',function(){if(el.currentTime>0.3) S.stalls++});
    }catch(e){}
  };
  try{
    var play=HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play=function(){track(this);return play.apply(this,arguments)};
  }catch(e){}
  var ms=function(v){return typeof v==='number'&&isFinite(v)?Math.round(v*1000):-1};
  S.take=function(){
    var best=null,bt=-1,running=0,i;
    for(i=0;i<S.ctx.length;i++){
      var c=S.ctx[i],st=null; try{st=c.playbackStats}catch(e){}
      var t=st?st.totalDuration:(c.state==='running'?c.currentTime:0);
      if(c.state==='running') running++;
      if(t>bt){bt=t;best=c}
    }
    var a=[S.ctx.length,running];
    if(best){
      var ps=null; try{ps=best.playbackStats}catch(e){}
      a.push(Math.round(best.sampleRate),ms(best.baseLatency),ms(best.outputLatency),ps?1:0,
        Math.round((ps?ps.totalDuration:best.currentTime)*10),ps?ps.underrunEvents:-1,ps?ms(ps.underrunDuration):-1,
        ps?ms(ps.averageLatency):-1,ps?ms(ps.maximumLatency):-1);
    }else a.push(0,-1,-1,0,0,-1,-1,-1,-1);
    try{var all=document.querySelectorAll('audio,video');for(i=0;i<all.length;i++) track(all[i])}catch(e){}
    var au=0,auP=0,vi=0,viP=0,drop=0,frames=0;
    for(i=0;i<S.media.length;i++){
      var el=S.media[i],on=!el.paused&&!el.ended;
      if(el.tagName==='VIDEO'){
        vi++; if(on) viP++;
        try{var q=el.getVideoPlaybackQuality();drop+=q.droppedVideoFrames;frames+=q.totalVideoFrames}catch(e){}
      }else{au++; if(on) auP++}
    }
    a.push(au,auP,vi,viP,S.waits,S.stalls,drop,frames,S.dry);
    return MODE+','+a.join(',');
  };
})();
""".trimIndent()
}
