/*
 * Picks light or dark mode before the page is drawn, so a dark page never flashes white.
 * Loaded synchronously in <head>. External file (no inline script), so a strict CSP can be added later.
 * Order: the visitor's saved choice (localStorage 'pt-theme'), else the device setting.
 */
(function () {
    'use strict';
    var saved = null;
    try {
        saved = window.localStorage.getItem('pt-theme');
    } catch (e) {
        saved = null; // storage blocked (private mode, strict settings): fall back to the device setting
    }
    var theme = (saved === 'light' || saved === 'dark')
        ? saved
        : (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light');
    document.documentElement.setAttribute('data-bs-theme', theme);
}());
