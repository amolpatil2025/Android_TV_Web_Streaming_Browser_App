package com.patilweb.tvstreambrowser.browser

/**
 * Small, self-contained scripts evaluated in pages. They only read media/focus state and move focus;
 * they never read form fields, cookies, storage or credentials, and nothing is bridged back to Kotlin
 * except the boolean results of [IS_PLAYING] / [mediaCommand].
 */
object PageScripts {

    /**
     * D-pad spatial navigation for pages that are not built for TV remotes. Runs after the page's own
     * key handlers and does nothing if the page already handled the key (defaultPrevented), when a text
     * field needs the arrow keys, or while an element is in fullscreen.
     */
    val SPATIAL_NAVIGATION = """
        (function () {
          if (window.__tvSpatNav) return;
          window.__tvSpatNav = true;
          if (/(^|\.)youtube\.com$/.test(location.hostname) && /^\/tv(\/|$)/.test(location.pathname)) return;
          var SEL = 'a[href],button,input:not([type=hidden]),select,textarea,summary,iframe,video[controls],' +
            '[tabindex]:not([tabindex="-1"]),[role=button],[role=link],[role=tab],[role=menuitem],' +
            '[role=option],[role=checkbox],[role=switch],[onclick],[contenteditable=""],[contenteditable=true]';
          var NATIVE = /^(A|BUTTON|INPUT|SELECT|TEXTAREA|SUMMARY|IFRAME|VIDEO)$/;
          function visible(e) {
            if (e.disabled) return false;
            var r = e.getBoundingClientRect();
            if (r.width < 2 || r.height < 2) return false;
            if (r.right < 0 || r.left > innerWidth) return false;
            var s = getComputedStyle(e);
            return s.visibility !== 'hidden' && s.display !== 'none' && s.pointerEvents !== 'none' && s.opacity !== '0';
          }
          function gap(a1, a2, b1, b2) { if (b2 < a1) return a1 - b2; if (b1 > a2) return b1 - a2; return 0; }
          function pick(dir, from) {
            var f = from ? from.getBoundingClientRect() : null;
            var list = document.querySelectorAll(SEL), best = null, bestScore = Infinity, i, e, t, p, s, score;
            for (i = 0; i < list.length; i++) {
              e = list[i];
              if (e === from || (from && (from.contains(e) || e.contains(from)))) continue;
              if (!visible(e)) continue;
              t = e.getBoundingClientRect();
              if (!f) {
                if (t.bottom < 0 || t.top > innerHeight) continue;
                score = t.top * 4 + t.left;
              } else {
                if (dir === 'down') { if (t.top < f.bottom - 4) continue; p = t.top - f.bottom; s = gap(f.left, f.right, t.left, t.right); }
                else if (dir === 'up') { if (t.bottom > f.top + 4) continue; p = f.top - t.bottom; s = gap(f.left, f.right, t.left, t.right); }
                else if (dir === 'right') { if (t.left < f.right - 4) continue; p = t.left - f.right; s = gap(f.top, f.bottom, t.top, t.bottom); }
                else { if (t.right > f.left + 4) continue; p = f.left - t.right; s = gap(f.top, f.bottom, t.top, t.bottom); }
                if (p < 0) p = 0;
                if (p > innerHeight * 1.5) continue;
                score = p + s * 3;
              }
              if (score < bestScore) { bestScore = score; best = e; }
            }
            return best;
          }
          function onKey(ev) {
            if (ev.defaultPrevented || ev.altKey || ev.ctrlKey || ev.metaKey) return;
            if (document.fullscreenElement || document.webkitFullscreenElement) return;
            var a = document.activeElement;
            if (a === document.body || a === document.documentElement) a = null;
            if (ev.key === 'Enter') {
              if (a && !NATIVE.test(a.tagName) && !a.isContentEditable) { ev.preventDefault(); a.click(); }
              return;
            }
            var dir = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right' }[ev.key];
            if (!dir) return;
            if (a) {
              var tag = a.tagName, type = (a.type || '').toLowerCase();
              if (tag === 'SELECT' || tag === 'VIDEO') return;
              if (tag === 'INPUT' && type === 'range') return;
              var textual = (tag === 'INPUT' && !/^(button|submit|reset|checkbox|radio|image|color|file)$/.test(type)) ||
                tag === 'TEXTAREA' || a.isContentEditable;
              if (textual && (dir === 'left' || dir === 'right')) return;
            }
            var next = pick(dir, a);
            if (!next) return;
            ev.preventDefault();
            if (!NATIVE.test(next.tagName) && !next.hasAttribute('tabindex')) next.setAttribute('tabindex', '-1');
            try { next.focus({ preventScroll: true }); } catch (x) { next.focus(); }
            next.scrollIntoView({ block: 'nearest', inline: 'nearest' });
          }
          function install() {
            window.addEventListener('keydown', onKey, false);
            var st = document.createElement('style');
            st.textContent = ':focus-visible{outline:3px solid #4DA3FF !important;outline-offset:2px !important;}';
            (document.head || document.documentElement).appendChild(st);
          }
          if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', install);
          else install();
        })();
    """.trimIndent()

    /** True if any main-frame media element is actively playing. */
    const val IS_PLAYING =
        "(function(){try{var m=document.querySelectorAll('video,audio');for(var i=0;i<m.length;i++){" +
            "var e=m[i];if(!e.paused&&!e.ended&&e.readyState>2)return true;}}catch(x){}return false;})()"

    const val PAUSE_ALL =
        "(function(){try{document.querySelectorAll('video,audio').forEach(function(m){m.pause();});}catch(x){}})()"

    enum class MediaCommand(val js: String) { TOGGLE("toggle"), PLAY("play"), PAUSE("pause"), FORWARD("ff"), REWIND("rw") }

    /** Applies a remote media key to the largest main-frame video. Returns true if a video was found. */
    fun mediaCommand(command: MediaCommand): String = """
        (function(c){var v=null,best=0;document.querySelectorAll('video').forEach(function(e){
          var r=e.getBoundingClientRect(),a=r.width*r.height;if(a>best){best=a;v=e;}});
          if(!v)return false;
          if(c==='toggle'){if(v.paused)v.play();else v.pause();}
          else if(c==='play')v.play();else if(c==='pause')v.pause();
          else if(c==='ff'){if(isFinite(v.duration))v.currentTime=Math.min(v.duration,v.currentTime+10);}
          else if(c==='rw'){v.currentTime=Math.max(0,v.currentTime-10);}
          return true;})('${command.js}')
    """.trimIndent()
}
