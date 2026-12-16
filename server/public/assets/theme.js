// One theme like the app: dark glass. Accent from the app's palette (Hellblau by default).
(function () {
  document.documentElement.setAttribute('data-theme', 'dark');
  try { localStorage.removeItem('avio-theme'); } catch (e) { /* private mode */ }
})();
