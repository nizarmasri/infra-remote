// Mock-only: injects the Android status bar and gesture pill into every .phone.
(function () {
  function sys() {
    return '<span class="sys">' +
      '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M5 12.5a10 10 0 0 1 14 0"/><path d="M8.5 16a5 5 0 0 1 7 0"/><circle cx="12" cy="19.5" r="1" fill="currentColor"/></svg>' +
      '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M3 20h3v-4H3zM8.5 20h3v-8h-3zM14 20h3V8h-3zM19.5 20h2.5V4h-2.5z"/></svg>' +
      '<svg viewBox="0 0 28 24" style="width:22px" fill="none" stroke="currentColor" stroke-width="1.6"><rect x="1.5" y="6" width="22" height="12" rx="3.5"/><rect x="4" y="8.5" width="15" height="7" rx="1.5" fill="currentColor" stroke="none"/><path d="M26 10.5v3" stroke-linecap="round"/></svg>' +
      '</span>';
  }
  function run() {
    document.querySelectorAll('.phone').forEach(function (p) {
      if (p.hasAttribute('data-nochrome')) return;
      var s = document.createElement('div');
      s.className = 'status';
      s.innerHTML = '<span>' + (p.getAttribute('data-time') || '20:41') + '</span><span class="cam"></span>' + sys();
      p.appendChild(s);
      var g = document.createElement('div'); g.className = 'gesture'; p.appendChild(g);
    });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', run); else run();
})();
