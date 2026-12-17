/*
 * Password field helpers. Convenience only: the server checks every rule again
 * (UserService.validatePassword), so nothing here is a security control.
 *
 *   data-reveal                      adds a Show/Hide button
 *   data-password-rules              live checklist of the password rules
 *   data-password-differs="otherId"  extra rule: must differ from field otherId
 *   data-password-confirm="otherId"  live "matches" check against field otherId
 *
 * A form with a failing rule is not submitted, so the typed values stay in place.
 */
(function () {
    'use strict';

    // Must match UserService.validatePassword.
    var SPECIALS = "!@#$%^&*()-_=+[]{};:'\",.<>/?\\|`~";
    var RULES = [
        { text: '10 to 100 characters', test: function (v) { return v.length >= 10 && v.length <= 100; } },
        { text: 'An uppercase letter (A-Z)', test: function (v) { return /\p{Lu}/u.test(v); } },
        { text: 'A lowercase letter (a-z)', test: function (v) { return /\p{Ll}/u.test(v); } },
        { text: 'A digit (0-9)', test: function (v) { return /\p{Nd}/u.test(v); } },
        { text: 'A special character, such as ! @ # $ %', test: function (v) {
            for (var i = 0; i < v.length; i++) {
                if (SPECIALS.indexOf(v.charAt(i)) >= 0) { return true; }
            }
            return false;
        } }
    ];

    var checkers = [];

    function setState(el, state, text) {
        el.classList.remove('text-success', 'text-danger', 'text-muted');
        el.classList.add(state === 'ok' ? 'text-success' : state === 'bad' ? 'text-danger' : 'text-muted');
        el.querySelector('.pw-mark').textContent = state === 'ok' ? '✓' : state === 'bad' ? '✗' : '•';
        if (text !== undefined) { el.querySelector('.pw-text').textContent = text; }
    }

    function makeLine(tag, text) {
        var el = document.createElement(tag);
        var mark = document.createElement('span');
        mark.className = 'pw-mark';
        mark.setAttribute('aria-hidden', 'true');
        var label = document.createElement('span');
        label.className = 'pw-text';
        label.textContent = text;
        el.appendChild(mark);
        el.appendChild(label);
        return el;
    }

    function setFieldValidity(input, touched, valid) {
        input.classList.toggle('is-invalid', touched && !valid);
        input.classList.toggle('is-valid', input.value !== '' && valid);
    }

    function addReveal(input) {
        var group = document.createElement('div');
        group.className = 'input-group has-validation';
        input.parentNode.insertBefore(group, input);
        group.appendChild(input);

        var button = document.createElement('button');
        button.type = 'button';
        button.className = 'btn btn-outline-secondary';
        button.textContent = 'Show';
        button.setAttribute('aria-pressed', 'false');
        button.setAttribute('aria-controls', input.id);
        button.addEventListener('click', function () {
            var show = input.type === 'password';
            input.type = show ? 'text' : 'password';
            button.textContent = show ? 'Hide' : 'Show';
            button.setAttribute('aria-pressed', String(show));
            input.focus();
        });
        group.appendChild(button);
    }

    // Insert after the field, or after its Show/Hide group.
    function insertAfterField(input, el) {
        var anchor = input.parentNode.classList.contains('input-group') ? input.parentNode : input;
        anchor.parentNode.insertBefore(el, anchor.nextSibling);
    }

    function addRules(input) {
        var rules = RULES.slice();
        var otherId = input.getAttribute('data-password-differs');
        var other = otherId ? document.getElementById(otherId) : null;
        if (other) {
            rules.push({ text: 'Different from your current password',
                         test: function (v) { return v !== other.value; } });
        }

        var list = document.createElement('ul');
        list.className = 'list-unstyled small mt-1 mb-0 pw-rules';
        list.id = input.id + 'Rules';
        list.hidden = true; // shown once the user starts typing (or submits), not before
        input.setAttribute('aria-describedby', list.id);
        var items = rules.map(function (rule) {
            var li = makeLine('li', rule.text);
            list.appendChild(li);
            return li;
        });
        insertAfterField(input, list);

        var checker = { input: input, touched: false };
        checker.update = function () {
            var v = input.value;
            var started = checker.touched || v !== '';
            // Shown after the first character, or when the form is submitted; then it stays visible.
            if (v !== '' || checker.submitted) { list.hidden = false; }
            var allOk = true;
            rules.forEach(function (rule, i) {
                var ok = v !== '' && rule.test(v);
                if (!ok) { allOk = false; }
                setState(items[i], ok ? 'ok' : started ? 'bad' : 'idle');
            });
            setFieldValidity(input, checker.touched, allOk);
            return allOk;
        };
        input.addEventListener('input', checker.update);
        // Leaving an empty field is not an error yet: it only turns red after typing or on submit.
        input.addEventListener('blur', function () { if (input.value !== '') { checker.touched = true; } checker.update(); });
        // The browser's own 'required' check stops the submit event, so also show the rules here.
        input.addEventListener('invalid', function () { checker.touched = true; checker.submitted = true; checker.update(); });
        if (other) { other.addEventListener('input', checker.update); }
        checker.update();
        checkers.push(checker);
    }

    function addConfirm(input) {
        var target = document.getElementById(input.getAttribute('data-password-confirm'));
        if (!target) { return; }

        var message = makeLine('div', '');
        message.className = 'small mt-1';
        message.id = input.id + 'Match';
        message.setAttribute('aria-live', 'polite');
        input.setAttribute('aria-describedby', message.id);
        insertAfterField(input, message);

        var checker = { input: input, touched: false };
        checker.update = function () {
            var ok = input.value !== '' && input.value === target.value;
            if (input.value === '' && !checker.touched) {
                setState(message, 'idle', 'Type the new password again.');
            } else {
                setState(message, ok ? 'ok' : 'bad', ok ? 'Passwords match.' : 'Does not match the new password.');
            }
            setFieldValidity(input, checker.touched, ok);
            return ok;
        };
        input.addEventListener('input', checker.update);
        target.addEventListener('input', checker.update);
        // Leaving an empty field is not an error yet: it only turns red after typing or on submit.
        input.addEventListener('blur', function () { if (input.value !== '') { checker.touched = true; } checker.update(); });
        checker.update();
        checkers.push(checker);
    }

    document.querySelectorAll('input[data-reveal]').forEach(addReveal);
    document.querySelectorAll('input[data-password-rules]').forEach(addRules);
    document.querySelectorAll('input[data-password-confirm]').forEach(addConfirm);

    document.querySelectorAll('form').forEach(function (form) {
        form.addEventListener('submit', function (event) {
            var firstBad = null;
            checkers.forEach(function (c) {
                if (c.input.form !== form) { return; }
                c.touched = true;
                c.submitted = true;
                if (!c.update() && !firstBad) { firstBad = c.input; }
            });
            if (firstBad) {
                event.preventDefault();
                firstBad.focus();
                return;
            }
            // Hide revealed passwords again so the browser never stores them as plain text fields.
            form.querySelectorAll('input[data-reveal]').forEach(function (input) { input.type = 'password'; });
        });
    });
}());
