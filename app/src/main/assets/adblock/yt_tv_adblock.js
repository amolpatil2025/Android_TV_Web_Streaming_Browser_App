// YouTube TV (youtube.com/tv) ad removal. The TV client receives its player response (with the ad schedule)
// inside the onesie media stream and decodes it with JSON.parse, so fetch/XHR pruning never sees it.
(function () {
  if (window.__tvYtAdBlock) return;
  window.__tvYtAdBlock = true;
  var stats = window.__tvAdStats = { schedules: 0, tiles: 0 };

  var MARKER = /"(adPlacements|playerAds|adSlots|adSlotRenderer|tvMastheadRenderer|adBreakHeartbeatParams|promotedVideoRenderer)"/;
  var AD_TILES = {
    adSlotRenderer: 1, tvMastheadRenderer: 1, promotedVideoRenderer: 1, compactPromotedVideoRenderer: 1,
    inFeedAdLayoutRenderer: 1, displayAdRenderer: 1, promotedSparklesWebRenderer: 1, bannerPromoRenderer: 1,
  };

  function stripSchedule(o) {
    if (!o || typeof o !== 'object') return;
    var hit = false;
    if (o.adPlacements) { o.adPlacements = []; hit = true; }
    if (o.adSlots) { o.adSlots = []; hit = true; }
    if (o.playerAds) { delete o.playerAds; hit = true; }
    if (o.adBreakHeartbeatParams) { delete o.adBreakHeartbeatParams; hit = true; }
    if (hit) stats.schedules++;
  }

  function isAdTile(item) {
    if (!item || typeof item !== 'object') return false;
    var keys = Object.keys(item);
    if (keys.length > 3) return false;
    for (var i = 0; i < keys.length; i++) if (AD_TILES[keys[i]]) return true;
    var tile = item.tileRenderer;
    return !!(tile && (tile.contentType === 'TILE_CONTENT_TYPE_AD' ||
      (tile.metadata && tile.metadata.tileMetadataRenderer && JSON.stringify(tile.metadata).indexOf('"AD_') >= 0)));
  }

  function walk(o, depth) {
    if (!o || typeof o !== 'object' || depth > 40) return;
    if (Array.isArray(o)) {
      for (var i = o.length - 1; i >= 0; i--) {
        if (isAdTile(o[i])) { o.splice(i, 1); stats.tiles++; } else walk(o[i], depth + 1);
      }
      return;
    }
    stripSchedule(o);
    for (var k in o) {
      if (Object.prototype.hasOwnProperty.call(o, k) && o[k] && typeof o[k] === 'object') {
        if (AD_TILES[k]) { delete o[k]; stats.tiles++; } else walk(o[k], depth + 1);
      }
    }
  }

  var nativeParse = JSON.parse;
  var patched = function parse(text, reviver) {
    var result = nativeParse.apply(this, arguments);
    try {
      if (typeof text === 'string' && text.length > 200 && MARKER.test(text)) walk(result, 0);
    } catch (e) {}
    return result;
  };
  patched.toString = function () { return nativeParse.toString(); };
  JSON.parse = patched;

  if (window.Response && Response.prototype.json) {
    var nativeJson = Response.prototype.json;
    Response.prototype.json = function () {
      return nativeJson.apply(this, arguments).then(function (r) { try { walk(r, 0); } catch (e) {} return r; });
    };
  }

  // If an ad still starts (e.g. a schedule delivered another way), jump it to the end and keep it muted.
  setInterval(function () {
    var ad = document.querySelector('ytlr-ad-badge, ytlr-ad-countdown, ytlr-skip-button-renderer, .ytlr-ad-progress-bar, [class*="ad-showing"]');
    var skip = document.querySelector('ytlr-skip-button-renderer, [class*="skip-button"]');
    if (skip && skip.offsetParent !== null) { try { skip.click(); } catch (e) {} }
    if (!ad || ad.offsetParent === null) return;
    var v = document.querySelector('video');
    if (v && isFinite(v.duration) && v.duration > 0 && v.duration < 180) { v.muted = true; v.currentTime = v.duration; }
  }, 500);

  var css = document.createElement('style');
  css.textContent = 'ytlr-ad-badge,ytlr-ad-countdown,ytlr-ad-overlay-renderer,ytlr-tv-masthead-renderer,' +
    'ytlr-ad-tile-renderer,ytlr-promoted-video-renderer{display:none!important}';
  (function add() { var h = document.head || document.documentElement; if (h) h.appendChild(css); else setTimeout(add, 10); })();
})();
