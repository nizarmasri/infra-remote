// Mock-only: ?theme=light|dark selects the token set (default dark).
// <img data-under="tv-rich"> shows the already-rendered screen beneath a sheet/dialog.
(function () {
  var m = /theme=(light|dark)/.exec(location.search), t = m ? m[1] : 'dark';
  var de = document.documentElement; de.setAttribute('data-theme', t);
  var w = /[?&]w=(\d+)/.exec(location.search), h = /[?&]h=(\d+)/.exec(location.search);
  if (w) { de.style.setProperty('--vw', w[1] + 'px'); if (+w[1] < 380) de.classList.add('compact'); }
  if (h) de.style.setProperty('--vh', h[1] + 'px');
  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('img[data-under]').forEach(function (i) {
      i.src = i.getAttribute('data-under') + '-' + t + '.png';
      i.style.cssText = 'position:absolute;left:0;top:0;width:412px;height:915px;z-index:0';
    });
  });
})();
