package app.couch.alhasapa.display

import java.util.Locale

/**
 * Drawing made light for a page that paints its whole world on a canvas, on a TV only and only for a site whose profile asks for it
 * ([DisplayProfile.tvLean], [DisplayProfile.tvPixelRatio]). Wonderhop (December 2026) is the first: "very laggy, stuttering and slow".
 *
 * What was found: Wonderhop paints a pixel-art world afresh for every picture, out of thousands of tiny rectangles and over a hundred
 * layers. More than half of the rectangles on its first screen lie outside the screen (whole schools of fish further on; in the journey
 * to the past the smoke of chimneys that are not in view: over eighty thousand a picture), many layers are painted full-size though they
 * are empty or hold one small thing, and a floor is six hundred copies one dot high. A desktop does not notice. With every thread six
 * times slower, about as a TV box runs it, that was 8 pictures a second on the first screen and 4 in the heaviest one, in slow motion
 * (the game's clock moves at most a twentieth of a second a picture), the page's thread always full, and every press waiting for it a
 * tenth to a quarter of a second. With what is here: 26 and 13, and a press waits for nothing.
 *
 * On the box itself (2.3.0) it "started well, and after five minutes it was back at the same lag" (2.3.1). Not that it grows heavier with
 * time: the site leads from one journey to the next, first through light places (the sky, the sea) and then, to the past and the future,
 * through heavy ones. One age of seventeen, with its smoking chimneys, costs ten times the others (95,000 rectangles a picture, nine
 * tenths of them out of sight), and two of our own savings had missed that journey: its screen-wide layers were not the ones taken out
 * (see `tvCss` in the table), and the whole screen was put together twice for every picture. In a browser that draws through a graphics
 * chip, an evening from end to end: from the third journey on the chip had three times the first one's work for each picture, and twice the
 * memory in use. Now both stay about where they were. The gathering was made lighter still too, and [PACE] asks for a frame only
 * when a picture is due.
 *
 * Three things, none of which knows anything about the game:
 *  - [RECTS]: what cannot be seen is not painted. Rectangles and layers outside the canvas are skipped, empty layers too, a layer is
 *    painted only where it holds something, and hundreds of tiny plain rectangles or small copies in a row are put together into one
 *    picture first. The canvas ends up with the pixels it would have had (`tools/lean_check.cjs` compares them over random drawings).
 *  - [PACE]: at most thirty pictures a second, and after each one a rest of a fifth of what it cost, the wait for the screen's next beat
 *    counted in. However slow the box and heavy the scene, about a sixth of the page's time stays free for what cannot wait: a press on
 *    the remote, typing, the sound's next notes. Left alone, such a page starts the next picture the moment the last one is done, and
 *    everything else queues behind it. (It was a third until the music was planned well ahead, see
 *    [app.couch.alhasapa.player.SoundBank]: now a sixth is enough.) The other way round holds too: while the page prepares the next part
 *    of its world it never stops queueing, and the pictures do not wait behind that.
 *  - [ratio]: the page is told of a screen with fewer dots, so a world made of large pixels is painted with fewer of them. Its text and
 *    buttons are ordinary page elements and stay as sharp as they were.
 *
 * What it reads of a canvas it only paints back onto the page; nothing is kept or sent. The report gets a count of pictures and what
 * they cost ([TAKE]).
 */
object LeanCanvas {
    /** Runs at document start. A page that has it already is left as it is. */
    fun ratio(r: Double): String = "(function(){if(window.__couchRatio)return;var R=$r;" +
        "try{Object.defineProperty(window,'__couchRatio',{value:R})}catch(e){window.__couchRatio=R}" +
        "try{Object.defineProperty(window,'devicePixelRatio',{configurable:true,enumerable:true,get:function(){return R},set:function(){}})}catch(e){}})();\n"

    /** The pictures so far, for the report: see [parse]. Empty where the script is not there. */
    const val TAKE = "(function(){try{return window.__couchPace?window.__couchPace.take():''}catch(e){return ''}})()"

    /** The time looked at, the pictures drawn in it, and all they cost the page's thread (the page's own code and the browser's painting). */
    data class Sample(val windowMs: Long, val pictures: Int, val costMs: Long)

    /** "\"20011,431,9120\"" (as evaluateJavascript returns it), or null. */
    fun parse(raw: String?): Sample? {
        val n = raw?.trim('"')?.split(',')?.map { it.trim().toLongOrNull() ?: return null }?.takeIf { it.size == 3 } ?: return null
        if (n[0] <= 0 || n[1] < 0 || n[2] < 0) return null
        return Sample(n[0], n[1].toInt(), n[2])
    }

    /** Follows one game: how it is drawn, once when there is something to say and once when it closes. */
    class Watch(private val host: String) {
        private var windowMs = 0L
        private var pictures = 0
        private var costMs = 0L
        private var said = 0L

        fun onSample(s: Sample): String? {
            windowMs += s.windowMs; pictures += s.pictures; costMs += s.costMs
            if (said > 0 || windowMs < MIN_WINDOW_MS || pictures == 0) return null
            return line("so far")
        }

        /** The last word, if the game went on for a while after the first. */
        fun closing(): String? = if (pictures > 0 && windowMs - said >= MIN_WINDOW_MS) line("in all") else null

        private fun line(scope: String): String {
            said = windowMs
            val s = windowMs / 1000.0
            return String.format(
                Locale.US, "drawing on %s, made lighter for the TV: %.0f pictures a second %s (%.0f s), %.0f ms of work each",
                host, pictures / s, scope, s, costMs.toDouble() / pictures,
            )
        }

        companion object {
            const val MIN_WINDOW_MS = 15_000L
        }
    }

    /** What cannot be seen is not painted, and tiny rectangles and copies go in one picture (see the class comment). Runs at document start, once. */
    internal const val RECTS = """(function(){
  if(window.__couchRects) return;
  var P=window.CanvasRenderingContext2D&&CanvasRenderingContext2D.prototype; if(!P||!P.getTransform) return;
  var D=Object.getOwnPropertyDescriptor, FS=D(P,'fillStyle'), GA=D(P,'globalAlpha'), GC=D(P,'globalCompositeOperation');
  if(!FS||!FS.set||!GA||!GA.set||!GC||!GC.set) return;
  var RECT=P.fillRect, IMAGE=P.drawImage, PUT=P.putImageData, CLEAR=P.clearRect, MOVE=P.translate, SAVE=P.save, BACK=P.restore, READ=P.getImageData;
  // FEW: fewer rectangles than this in a row are painted as they are. SPARSE: so are rectangles scattered over more dots than this each.
  // MANY: small copies of one canvas in one picture before it is worth reading. A copy counts for as many rectangles as COPY.
  // ROOM: the most dots a canvas can have and still get a sheet of its own size (see open).
  var K=Symbol('couch'), CAP=8192, FEW=400, SPARSE=40, MANY=48, COPY=13, ROOM=524288, stat={gathered:0,copies:0,pictures:0,plain:0,images:0,cropped:0,skipped:0};
  if(new Uint8Array(new Uint32Array([1]).buffer)[0]!==1) return;
  try{Object.defineProperty(window,'__couchRects',{value:stat})}catch(e){window.__couchRects=stat}
  var seen=new Map(), names=new Map();
  function pack(r,g,b){return (0xff000000|b<<16|g<<8|r)>>>0}
  // A plain opaque colour as the four bytes of one dot; -1 for anything else (see-through, a name the browser has not spelled out yet).
  function colour(s){
    var v=seen.get(s); if(v!==undefined) return v;
    var m; v=-1;
    if((m=/^#([0-9a-f]{6})$/i.exec(s))){m=parseInt(m[1],16);v=pack(m>>16,m>>8&255,m&255)}
    else if((m=/^#([0-9a-f])([0-9a-f])([0-9a-f])$/i.exec(s))) v=pack(parseInt(m[1],16)*17,parseInt(m[2],16)*17,parseInt(m[3],16)*17);
    else if((m=/^rgb\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)$/i.exec(s))&&m[1]<256&&m[2]<256&&m[3]<256) v=pack(+m[1],+m[2],+m[3]);
    if(seen.size>20000) seen.clear();
    seen.set(s,v); return v;
  }
  function name(v){
    var s=names.get(v); if(s!==undefined) return s;
    s='#'+(0x1000000|(v&255)<<16|v&0xff00|v>>>16&255).toString(16).slice(1);
    if(names.size>20000) names.clear();
    names.set(v,s); return s;
  }
  // What we know of one canvas: its colour and mode, where its corner is, which part of it holds something, and the rectangles waiting.
  function State(ctx){
    var a=ctx.getContextAttributes&&ctx.getContextAttributes();
    this.ctx=ctx; this.solid=!!a&&a.alpha===false; this.raw=this.solid; this.snap=null; this.uses=this.turn=this.takes=0; this.from=[];
    this.usual=!a||((!a.colorSpace||a.colorSpace==='srgb')&&a.colorType!=='float16'); this.x0=this.y0=this.x1=this.y1=0; this.empty(); this.clip=0; this.clips=[];
    this.n=this.k=this.much=0; this.full=FEW; this.q=null; this.sheet=null; this.odd=false; this.listed=false; this.shift=false; this.e=this.f=this.w=this.h=0;
    this.lazy=false; this.style=null; this.col=-1; this.alpha=this.over=this.light=this.easy=this.plain=false;
    this.left=this.top=this.right=this.bottom=0; this.reread(); this.where();
  }
  // The canvas painted on last and where its edges are, kept at hand for fillRect.
  var last=null, L=0, T=0, R=0, B=0;
  var S=State.prototype;
  S.reread=function(){
    var c=this.ctx, s=FS.get.call(c), g=GC.get.call(c);
    this.lazy=false; this.style=typeof s==='string'?s:null; this.col=this.style===null?-1:colour(s);
    this.alpha=GA.get.call(c)===1; this.over=g==='source-over'; this.light=g==='lighter'; this.set();
  };
  S.set=function(){if(last===this.ctx) last=null; this.easy=this.shift&&(this.over||this.light)&&!this.odd&&!this.raw&&this.usual; this.plain=this.easy&&this.alpha&&this.over&&this.col>=0};
  // One without transparency turns black with the first thing painted on it, wherever that falls: so the first always goes through.
  S.done=function(){if(this.raw){this.raw=false;this.set()}};
  // Moves by whole dots are followed here; a canvas that is turned or scaled is left to the browser.
  S.where=function(){
    var t=this.ctx.getTransform(), c=this.ctx.canvas;
    this.shift=t.a===1&&t.b===0&&t.c===0&&t.d===1&&t.e===(t.e|0)&&t.f===(t.f|0); this.e=t.e|0; this.f=t.f|0; this.w=c.width; this.h=c.height;
    this.edges();
  };
  S.edges=function(){this.left=0-this.e; this.top=0-this.f; this.right=this.w-this.e; this.bottom=this.h-this.f; this.set()};
  S.tell=function(){if(this.lazy){this.lazy=false;FS.set.call(this.ctx,this.style)}};
  // The box that may hold something only grows, until the canvas is emptied. (One without transparency is never empty: it is black.)
  S.empty=function(){if(this.snap) this.loose();this.blank=!this.solid;this.all=this.solid};
  S.any=function(){if(this.snap) this.loose();this.blank=false;this.all=true};
  S.grow=function(x0,y0,x1,y1){
    if(this.snap) this.loose(); if(this.all) return; x0=Math.max(0,Math.floor(x0));y0=Math.max(0,Math.floor(y0));x1=Math.min(this.w,Math.ceil(x1));y1=Math.min(this.h,Math.ceil(y1));
    if(!(x1>x0&&y1>y0)) return;
    if(this.blank){this.blank=false;this.x0=x0;this.y0=y0;this.x1=x1;this.y1=y1;return}
    if(x0<this.x0)this.x0=x0;if(y0<this.y0)this.y0=y0;if(x1>this.x1)this.x1=x1;if(y1>this.y1)this.y1=y1;
  };
  // Its dots as they were read are no longer right: whoever waits to copy from it does so first.
  S.loose=function(){this.snap=null;all()};
  function of(ctx){return ctx[K]||(ctx[K]=new State(ctx))}

  // A sheet: where dots are put together before they are painted as one picture. Always empty while nobody uses it. (x,y): where on the
  // canvas it begins; x0..y1: the part of it that holds something.
  var stamp=0, pool=[];
  function sheet(bw,bh){
    var w=(bw+127)&~127, h=(bh+31)&~31, i, d;
    for(i=0;i<pool.length;i++){d=pool[i];if(d.w===w&&d.h===h&&!d.busy&&d.at!==stamp){d.busy=true;return d}}
    var c=document.createElement('canvas');c.width=w;c.height=h;var g=get.call(c,'2d',{willReadFrequently:true}),img=g.createImageData(w,h);
    d={w:w,h:h,c:c,g:g,img:img,px:new Uint32Array(img.data.buffer),at:0,busy:true,x:0,y:0,x0:0,y0:0,x1:0,y1:0};
    if(pool.length>=12){for(i=0;i<pool.length&&pool[i].busy;i++);pool.splice(i,1)} pool.push(d); return d;
  }
  function wipe(d){for(var y=d.y0;y<d.y1;y++) d.px.fill(0,y*d.w+d.x0,y*d.w+d.x1);d.busy=false;d.at=stamp}
  // Where all that waits lies on the canvas.
  var x0=0, y0=0, x1=0, y1=0;
  function box(s){
    var q=s.q, m=s.n*5, i, x, y, r, b; x0=s.w;y0=s.h;x1=0;y1=0;
    for(i=0;i<m;i+=5){x=q[i];y=q[i+1];r=x+q[i+2];b=y+q[i+3];if(x<x0)x0=x;if(y<y0)y0=y;if(r>x1)x1=r;if(b>y1)y1=b}
    if(x0<0)x0=0;if(y0<0)y0=0;if(x1>s.w)x1=s.w;if(y1>s.h)y1=s.h;
    return s.much>=FEW&&(x1-x0)*(y1-y0)<=s.much*SPARSE;
  }
  // All that waits, dot by dot onto a sheet of bw by bh.
  function lay(s,d,bw,bh){
    var q=s.q, from=s.from, m=s.n*5, i, v;
    for(i=0;i<m;i+=5){
      v=q[i+4];
      if(v>=0) copy(from[v],from[v+1],from[v+2],q[i+2],q[i+3],d.px,d.w,q[i]-d.x,q[i+1]-d.y,bw,bh); else fill(d.px,d.w,q[i]-d.x,q[i+1]-d.y,q[i+2],q[i+3],bw,bh,v);
    }
    if(s.k){s.k=0;s.from=[]}
  }
  function fill(px,W,x,y,w,h,bw,bh,v){
    if(w===1&&h===1){px[y*W+x]=v;return}
    var r=x+w,b=y+h,o,k; if(x<0)x=0;if(y<0)y=0;if(r>bw)r=bw;if(b>bh)b=bh;
    for(;y<b;y++){o=y*W;if(r-x>16)px.fill(v,o+x,o+r);else for(k=x;k<r;k++)px[o+k]=v}
  }
  // Many are waiting on one canvas, close together: it gets a sheet of its own size, and whatever follows goes straight onto that.
  function open(s){
    if(s.w*s.h>ROOM||!box(s)){s.full=s.much*2;return}
    var d=sheet(s.w,s.h); d.x=d.y=0; lay(s,d,s.w,s.h); d.x0=x0;d.y0=y0;d.x1=x1;d.y1=y1; s.sheet=d;
  }
  function onto(d,x,y,r,b){if(x<d.x0)d.x0=x<0?0:x;if(y<d.y0)d.y0=y<0?0:y;if(r>d.x1)d.x1=r;if(b>d.y1)d.y1=b}
  // What waits is not to be painted at all.
  function drop(s){var d=s.sheet;if(d!==null){s.sheet=null;d.x1=Math.min(d.x1,s.w);d.y1=Math.min(d.y1,s.h);wipe(d)} s.n=s.much=0;s.full=FEW;if(s.k){s.k=0;s.from=[]}}
  // The rectangles waiting, painted: one by one, or put together dot by dot and painted as one picture when they are many and close.
  function flush(s){
    var n=s.n, d=s.sheet, c=s.ctx, q=s.q, from=s.from, m=n*5, i, v, o, x, y, bw, bh; if(!n) return;
    if(d!==null){s.sheet=null;d.x1=Math.min(d.x1,s.w);d.y1=Math.min(d.y1,s.h)}
    else if(box(s)&&x1-x0<=4096&&y1-y0<=4096){
      d=sheet(x1-x0,y1-y0); d.x=x0;d.y=y0;d.x0=d.y0=0;d.x1=x1-x0;d.y1=y1-y0; lay(s,d,d.x1,d.y1);
    }
    s.n=s.much=0; s.full=FEW;
    if(d!==null){
      x=d.x+d.x0; y=d.y+d.y0; bw=d.x1-d.x0; bh=d.y1-d.y0; s.grow(x,y,x+bw,y+bh);
      if(bw>0&&bh>0){PUT.call(d.g,d.img,0,0,d.x0,d.y0,bw,bh); IMAGE.call(c,d.c,d.x0,d.y0,bw,bh,x-s.e,y-s.f,bw,bh)}
      wipe(d); stat.gathered+=n; stat.pictures++; return;
    }
    if(s.k){s.k=0;s.from=[]} s.grow(x0,y0,x1,y1);
    for(i=0,o=null;i<m;i+=5){
      v=q[i+4]; x=q[i]-s.e; y=q[i+1]-s.f; bw=q[i+2]; bh=q[i+3];
      if(v>=0){IMAGE.call(c,from[v].canvas,from[v+1],from[v+2],bw,bh,x,y,bw,bh);continue}
      if(v!==o){o=v;FS.set.call(c,name(v))}RECT.call(c,x,y,bw,bh);
    }
    stat.plain+=n; if(o!==null) s.lazy=true;
  }
  // A copy put in its place: of each row the part that holds something, whole where it has no holes.
  function copy(p,sx,sy,w,h,px,W,x,y,bw,bh){
    var b=y+h, d=x-sx, i, o, k, r, t; if(y<0){sy-=y;y=0} if(b>bh)b=bh;
    for(;y<b;y++,sy++){
      k=p.a[sy]; r=p.b[sy]; k=(k>sx?k:sx)+d; r=(r<sx+w?r:sx+w)+d; if(k<0)k=0; if(r>bw)r=bw; if(k>=r) continue;
      i=sy*p.w+k-d; o=y*W;
      if(p.rows[sy]===0&&r-k>32) px.set(p.px.subarray(i,i+r-k),o+k); else for(;k<r;k++,i++){t=p.px[i];if(t!==0)px[o+k]=t}
    }
  }
  // Once in a while a canvas is read: when a picture is made of many small copies of it (a floor, row by row). Of each row: where it begins
  // to hold something and where that ends (a, b), and whether what is in between is without holes (0), with (1), or has see-through dots (2),
  // which only the browser blends. One that keeps changing is not read again and again.
  function read(s){
    var w=s.w, h=s.h, x, y, i, t, f, l, m; s.takes++; if(!(w*h>0&&w*h<=1048576)) return null;
    try{
      var px=new Uint32Array(READ.call(s.ctx,0,0,w,h).data.buffer), rows=new Uint8Array(h), a=new Int32Array(h), b=new Int32Array(h);
      for(y=0;y<h;y++){
        for(l=-1,f=m=x=0,i=y*w;x<w;x++,i++){t=px[i]>>>24;if(t===0) continue;if(t!==255){f=2;break}if(l<0)l=x;m++;b[y]=x+1}
        a[y]=l<0?0:l; rows[y]=f===2?2:m===b[y]-a[y]?0:1;
      }
      return s.snap={canvas:s.ctx.canvas,w:w,px:px,rows:rows,a:a,b:b};
    }catch(e){s.takes=9;return null}
  }
  // One small copy at its own size, dot on dot: true when it waits with the rectangles.
  function gather(s,src,sx,sy,x,y,w,h){
    if(sx!==(sx|0)||sy!==(sy|0)||x!==(x|0)||y!==(y|0)||w!==(w|0)||h!==(h|0)||w<1||h<1||sx<0||sy<0||sx+w>src.w||sy+h>src.h||!src.usual||src.solid) return false;
    var p=src.snap, i;
    if(!p){if(src.turn!==turn){src.turn=turn;src.uses=0;wake()} if(++src.uses<MANY||src.takes>=3||!(p=read(src))) return false}
    for(i=sy;i<sy+h;i++) if(p.rows[i]===2) return false;
    x+=s.e; y+=s.f; stat.copies++;
    if(s.sheet!==null){s.n++;onto(s.sheet,x,y,x+w,y+h);copy(p,sx,sy,w,h,s.sheet.px,s.sheet.w,x,y,s.w,s.h);return true}
    i=room(s); s.from.push(p,sx,sy); s.k++; put(s,i,x,y,w,h,s.from.length-3,COPY); return true;
  }
  function room(s){
    if(s.n>=CAP) flush(s);
    var i=s.n*5, q=s.q, r; if(q===null) s.q=new Int32Array(320); else if(i===q.length){r=new Int32Array(i*2);r.set(q);s.q=r} return i;
  }
  function put(s,i,x,y,w,h,v,m){var q=s.q;q[i]=x;q[i+1]=y;q[i+2]=w;q[i+3]=h;q[i+4]=v;s.n++;if(!s.listed) mark(s);if((s.much+=m)>=s.full) open(s)}
  var list=[], due=false, turn=1;
  function next(){turn++;all()}
  // One list for all, taken from one by one: a canvas about to be painted on can, in the middle of this, ask that those who copy from it go first.
  function all(){due=false;stamp++;var s;while((s=list.shift())){s.listed=false;try{flush(s)}catch(e){}}}
  function wake(){if(!due){due=true;Promise.resolve().then(next)}}
  function mark(s){s.listed=true;list.push(s);wake()}

  // Kept small on purpose: a page can ask for a hundred thousand of these a picture, most of them outside the canvas.
  P.fillRect=function(x,y,w,h){
    if(this===last&&w>=0&&h>=0&&(y- -h<=T||x>=R||x- -w<=L||y>=B)) return;
    inside(this,x,y,w,h);
  };
  function inside(c,x,y,w,h){
    var s=c[K]||of(c), d;
    if(c!==last&&s.easy){last=c;L=s.left;T=s.top;R=s.right;B=s.bottom;if(w>=0&&h>=0&&(y- -h<=T||x>=R||x- -w<=L||y>=B)) return}
    if(s.plain&&x===(x|0)&&y===(y|0)&&w===(w|0)&&h===(h|0)&&w>0&&h>0){
      d=s.sheet; x+=s.e; y+=s.f;
      if(d!==null){s.n++;onto(d,x,y,x+w,y+h);fill(d.px,d.w,x,y,w,h,s.w,s.h,s.col);return}
      put(s,room(s),x,y,w,h,s.col,1); return;
    }
    if(s.n) flush(s); s.tell(); x=+x;y=+y;w=+w;h=+h;
    if(s.easy&&w>=0&&h>=0) s.grow(x+s.e,y+s.f,x+s.e+w,y+s.f+h); else s.any();
    RECT.call(c,x,y,w,h); s.done();
  }
  Object.defineProperty(P,'fillStyle',{configurable:true,enumerable:FS.enumerable,
    get:function(){var s=this[K];if(s)s.tell();return FS.get.call(this)},
    set:function(v){
      var s=this[K]||of(this);
      if(typeof v==='string'){
        if(v===s.style) return;
        var c=colour(v);
        if(c>=0){s.style=v;s.col=c;s.lazy=true;s.plain=s.easy&&s.alpha&&s.over;return}
      }
      if(s.n) flush(s); s.tell();
      FS.set.call(this,v); var now=FS.get.call(this); s.style=typeof now==='string'?now:null; s.col=s.style!==null?colour(now):-1; s.set();
    }});
  Object.defineProperty(P,'globalAlpha',{configurable:true,enumerable:GA.enumerable,get:GA.get,
    set:function(v){var s=this[K]||of(this);if(s.n&&v!==1) flush(s);GA.set.call(this,v);s.alpha=GA.get.call(this)===1;s.set()}});
  Object.defineProperty(P,'globalCompositeOperation',{configurable:true,enumerable:GC.enumerable,get:GC.get,
    set:function(v){var s=this[K]||of(this);if(s.n&&v!=='source-over') flush(s);GC.set.call(this,v);var g=GC.get.call(this);s.over=g==='source-over';s.light=g==='lighter';s.set()}});
  // Shadows and filters change what a rectangle looks like: a canvas that uses them is left to the browser from then on.
  ['shadowBlur','shadowColor','shadowOffsetX','shadowOffsetY','filter'].forEach(function(k){var d=D(P,k);if(!d||!d.set)return;
    Object.defineProperty(P,k,{configurable:true,enumerable:d.enumerable,get:d.get,set:function(v){var s=this[K]||of(this);if(s.n) flush(s);s.odd=true;s.set();s.any();d.set.call(this,v)}})});
  // Everything else a canvas can do: what waits is painted first.
  function first(k,after,uses,puts){var f=P[k];if(typeof f!=='function')return;P[k]=function(){var s=this[K]||of(this);if(s.n) flush(s);if(uses) s.tell();if(puts) s.any();var r=f.apply(this,arguments);if(puts) s.done();if(after) after(s);return r}}
  ['scale','rotate','transform','setTransform','resetTransform'].forEach(function(k){first(k,function(s){s.where()})});
  P.translate=function(x,y){
    var s=this[K]||of(this); if(s.n) flush(s); MOVE.apply(this,arguments);
    if(s.shift&&x===(x|0)&&y===(y|0)){s.e+=x;s.f+=y;s.edges()} else s.where();
  };
  ['fill','fillText'].forEach(function(k){first(k,null,true,true)});
  ['stroke','strokeRect','strokeText','drawFocusIfNeeded'].forEach(function(k){first(k,null,false,true)});
  first('getImageData'); first('clip',function(s){s.clip=1});
  P.clearRect=function(x,y,w,h){
    var s=this[K]||of(this);
    if(s.shift&&!s.clip&&x<=s.left&&y<=s.top&&x+w>=s.right&&y+h>=s.bottom){drop(s);if(s.blank) return;s.empty()}
    if(s.n) flush(s); if(s.snap) s.loose(); CLEAR.call(this,x,y,w,h); s.done();
  };
  P.putImageData=function(d,x,y){var s=this[K]||of(this);if(s.n) flush(s);if(arguments.length!==3||!d) s.any(); else s.grow(+x,+y,+x+d.width,+y+d.height);PUT.apply(this,arguments);s.done()};
  P.save=function(){var s=this[K]||of(this);s.tell();s.clips.push(s.clip);return SAVE.call(this)};
  // (With nothing saved to go back to, everything stays: so the browser has to know the colour in use.)
  P.restore=function(){var s=this[K]||of(this);if(s.n) flush(s);if(s.clips.length) s.clip=s.clips.pop(); else s.tell();BACK.call(this);s.reread();s.where()};
  first('reset',function(s){s.odd=false;s.raw=s.solid;s.clip=0;s.clips=[];s.empty();s.reread();s.where()},false,true);
  function source(c){try{var s=c&&c.__couchCtx;if(s&&s[K]&&s[K].n) flush(s[K])}catch(e){}}
  // A picture painted onto the canvas. Of another canvas at its own size: only the box that holds something; nothing at all when that is
  // empty or falls outside.
  P.drawImage=function(img,a,b,c,d,e,f,g,h){
    var s=this[K]||of(this), n=arguments.length, sx=0, sy=0, sw, sh, dx, dy, dw, dh, t=img&&img.__couchCtx, src=t&&t[K];
    if(n>=9){sx=a;sy=b;sw=c;sh=d;dx=e;dy=f;dw=g;dh=h}
    else {sw=src?img.width:0;sh=src?img.height:0;dx=a;dy=b;dw=n>=5?c:sw;dh=n>=5?d:sh}
    sx=+sx;sy=+sy;sw=+sw;sh=+sh;dx=+dx;dy=+dy;dw=+dw;dh=+dh;
    var sized=s.easy&&(src||n>=5)&&dw>=0&&dh>=0;
    if(sized&&(dx>=s.right||dy>=s.bottom||dx+dw<=s.left||dy+dh<=s.top)){stat.skipped++;return}
    if(src){
      if(src.n) flush(src);
      if(sized&&!src.all&&src!==s&&sw>0&&sh>0){
        if(src.blank){stat.skipped++;return}
      }
      if(sized&&s.alpha&&s.over&&src!==s&&sw===dw&&sh===dh&&sw*sh<=1024&&gather(s,src,sx,sy,dx,dy,sw,sh)) return;
      if(sized&&!src.all&&src!==s&&sw>0&&sh>0){
        if(sw===dw&&sh===dh&&sw*sh>4096){
          var x0=Math.max(sx,src.x0-1,0),y0=Math.max(sy,src.y0-1,0),x1=Math.min(sx+sw,src.x1+1,img.width),y1=Math.min(sy+sh,src.y1+1,img.height);
          if(!(x1>x0&&y1>y0)){stat.skipped++;return}
          if((x1-x0)*(y1-y0)<sw*sh*.8){
            if(s.n) flush(s); stat.cropped++; stat.images++; dx+=x0-sx; dy+=y0-sy;
            s.grow(dx+s.e-1,dy+s.f-1,dx+s.e+x1-x0+1,dy+s.f+y1-y0+1);
            return IMAGE.call(this,img,x0,y0,x1-x0,y1-y0,dx,dy,x1-x0,y1-y0);
          }
        }
      }
    }
    if(s.n) flush(s); stat.images++;
    if(sized) s.grow(dx+s.e-1,dy+s.f-1,dx+s.e+dw+1,dy+s.f+dh+1); else s.any();
    IMAGE.apply(this,arguments); s.done();
  };
  // Whoever else takes a canvas's picture gets it with nothing waiting.
  function given(p,k){var f=p&&p[k];if(typeof f!=='function')return;p[k]=function(){for(var i=0;i<arguments.length;i++) if(arguments[i]&&typeof arguments[i]==='object') source(arguments[i]);return f.apply(this,arguments)}}
  given(P,'createPattern');
  var O=window.OffscreenCanvasRenderingContext2D; if(O){given(O.prototype,'drawImage');given(O.prototype,'createPattern')}
  [window.WebGLRenderingContext,window.WebGL2RenderingContext].forEach(function(G){if(G){given(G.prototype,'texImage2D');given(G.prototype,'texSubImage2D')}});
  given(window,'createImageBitmap');
  var C=HTMLCanvasElement.prototype, get=C.getContext;
  C.getContext=function(t){var c=get.apply(this,arguments);if(t==='2d'&&c&&!this.__couchCtx){try{Object.defineProperty(this,'__couchCtx',{value:c});of(c)}catch(e){}}return c};
  ['toDataURL','toBlob','captureStream','transferControlToOffscreen'].forEach(function(k){var f=C[k];if(typeof f==='function')C[k]=function(){source(this);return f.apply(this,arguments)}});
  // A new size, set either way, empties the canvas and puts everything about it back to the start.
  function sized(c,set){
    var x=c.__couchCtx, s=x&&x[K], r; if(s){drop(s);if(s.snap) s.loose()}
    r=set(); if(s){s.odd=false;s.raw=s.solid;s.clip=0;s.clips=[];s.empty();s.reread();s.where()} return r;
  }
  ['width','height'].forEach(function(k){var d=D(C,k);if(!d||!d.set)return;Object.defineProperty(C,k,{configurable:true,enumerable:d.enumerable,get:d.get,
    set:function(v){var c=this;sized(c,function(){d.set.call(c,v)})}})});
  ['setAttribute','removeAttribute'].forEach(function(k){var f=C[k];C[k]=function(a){
    var c=this,l=arguments; return /^(width|height)$/i.test(a)?sized(c,function(){return f.apply(c,l)}):f.apply(c,l)}});
})();
"""

    /**
     * At most thirty pictures a second, and a rest after each of a fifth of what it cost (see the class comment). The cost is counted from the
     * page's first line to the moment the browser has painted too: a task of our own, given then, comes only after that. Runs at document start, once.
     */
    internal const val PACE = """(function(){
  if(window.__couchPace) return;
  var raf=window.requestAnimationFrame, caf=window.cancelAnimationFrame;
  if(typeof raf!=='function'||typeof caf!=='function'||typeof MessageChannel!=='function') return;
  // The browser is asked for a frame only when a picture is due, and whichever it gives is used: one asked for too early would put the whole
  // screen together for nothing. When it gives the next frame to begin, it is asked LEAD before that; when it gives the one that has already
  // begun, on time. WAIT: what the wait for the screen's next beat adds to a rest by itself, at the least.
  var EVERY=1000/30, REST=1/5, LONGEST=60, LEAD=11, WAIT=4, now=function(){return performance.now()};
  var q=new Map(), running=null, id=0, asked=false, drawing=false, base=-1e9, end=0, began=0, cost=0, at=0, S={n:0,ms:0,t0:now()};
  try{Object.defineProperty(window,'__couchPace',{value:S})}catch(e){window.__couchPace=S}
  S.take=function(){var t=now(),r=[Math.round(t-S.t0),S.n,Math.round(S.ms)].join(',');S.n=0;S.ms=0;S.t0=t;return r};
  // Our own two steps between pictures (it is painted; its rest is over) go ahead of whatever the page has queued. While Wonderhop prepares
  // a part of its world it keeps the queue full, and each step waited behind a slice of that: a third fewer pictures, right as a journey starts.
  var ch=new MessageChannel(), sch=window.scheduler, post=sch&&typeof sch.postTask==='function'?sch.postTask:null;
  ch.port1.onmessage=done;
  function soon(f,d){
    if(post) post.call(sch,f,d>0?{priority:'user-blocking',delay:d}:{priority:'user-blocking'}); else if(d>0) setTimeout(f,d); else ch.port2.postMessage(0);
  }
  function done(){end=now();var c=end-began;S.n++;S.ms+=c;cost=cost?cost*.75+c*.25:c;drawing=false;ask()}
  function next(){at=now();raf.call(window,go)}
  function ask(){
    if(asked||drawing||!q.size) return; asked=true;
    var d=Math.max(base+EVERY,end+Math.min(LONGEST,cost*REST-WAIT))-now();
    if(d>0) soon(next,d); else next();
  }
  function go(t){
    asked=false; if(!q.size) return;
    running=q; q=new Map(); base=t>at?t-LEAD:at-1; began=now(); drawing=true;
    running.forEach(function(cb){try{cb.call(window,t)}catch(e){setTimeout(function(){throw e})}});
    running=null; soon(done,0);
  }
  window.requestAnimationFrame=function(cb){if(typeof cb!=='function') return raf.call(window,cb);q.set(++id,cb);ask();return id};
  window.cancelAnimationFrame=function(i){if(!q.delete(i)&&!(running&&running.delete(i))) caf.call(window,i)};
})();
"""
}
