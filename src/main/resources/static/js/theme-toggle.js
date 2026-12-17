/*
 * The sun/moon button in the header (button[data-theme-toggle]).
 * Clicking switches light/dark and remembers the choice in localStorage 'pt-theme'.
 * Until the visitor chooses, the page follows the device setting, also when it changes.
 */
(function () {
    'use strict';
    var KEY = 'pt-theme';
    var root = document.documentElement;
    var buttons = document.querySelectorAll('button[data-theme-toggle]');

    function current() {
        return root.getAttribute('data-bs-theme') === 'dark' ? 'dark' : 'light';
    }

    function saved() {
        try {
            return window.localStorage.getItem(KEY);
        } catch (e) {
            return null;
        }
    }

    function label() {
        var dark = current() === 'dark';
        buttons.forEach(function (button) {
            button.setAttribute('aria-pressed', dark ? 'true' : 'false');
            button.setAttribute('aria-label', dark ? 'Switch to light mode' : 'Switch to dark mode');
            button.setAttribute('title', dark ? 'Switch to light mode' : 'Switch to dark mode');
        });
    }

    function apply(theme) {
        root.setAttribute('data-bs-theme', theme);
        label();
    }

    buttons.forEach(function (button) {
        button.addEventListener('click', function () {
            var next = current() === 'dark' ? 'light' : 'dark';
            try {
                window.localStorage.setItem(KEY, next);
            } catch (e) {
                // Storage blocked: the switch still works for this page.
            }
            apply(next);
        });
    });

    if (window.matchMedia) {
        var query = window.matchMedia('(prefers-color-scheme: dark)');
        var follow = function (event) {
            if (saved() !== 'light' && saved() !== 'dark') {
                apply(event.matches ? 'dark' : 'light');
            }
        };
        if (query.addEventListener) {
            query.addEventListener('change', follow);
        } else if (query.addListener) {
            query.addListener(follow);
        }
    }

    label();
}());
