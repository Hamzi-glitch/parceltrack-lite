/*
 * Proof-of-delivery photo on the Rider's parcel page.
 *
 * - Shows a preview of the chosen photo with a "Remove photo" button, so the Rider can change
 *   their mind. Nothing is sent until they submit the form.
 * - Checks type and size as soon as a file is chosen, with a clear message. The server checks
 *   everything again (type, real image content, 2 MB limit); these checks are only for comfort.
 * - In the status form, the photo field only shows (and is only required) when "Delivered" is
 *   picked, and the button reads "Confirm delivered".
 */
(function () {
    'use strict';

    var MAX_BYTES = 2 * 1024 * 1024; // matches spring.servlet.multipart.max-file-size=2MB
    var ALLOWED = /\.(jpe?g|png)$/i;

    function formatSize(bytes) {
        return bytes >= 1024 * 1024
            ? (bytes / (1024 * 1024)).toFixed(1) + ' MB'
            : Math.max(1, Math.round(bytes / 1024)) + ' KB';
    }

    function setUpPhotoSection(section) {
        var input = section.querySelector('[data-photo-input]');
        var error = section.querySelector('[data-photo-error]');
        var preview = section.querySelector('[data-photo-preview]');
        var img = section.querySelector('[data-photo-img]');
        var info = section.querySelector('[data-photo-info]');
        var remove = section.querySelector('[data-photo-remove]');
        var objectUrl = null;
        if (!input) {
            return null;
        }

        function clearPreview() {
            if (objectUrl) {
                URL.revokeObjectURL(objectUrl);
                objectUrl = null;
            }
            img.removeAttribute('src');
            preview.hidden = true;
        }

        function showError(message) {
            error.textContent = message;
            error.hidden = !message;
            input.classList.toggle('is-invalid', !!message);
        }

        function clear() {
            input.value = '';
            clearPreview();
            showError('');
        }

        input.addEventListener('change', function () {
            clearPreview();
            showError('');
            var file = input.files && input.files[0];
            if (!file) {
                return;
            }
            if (!ALLOWED.test(file.name)) {
                input.value = '';
                showError('Please choose a JPG or PNG photo.');
                return;
            }
            if (file.size > MAX_BYTES) {
                input.value = '';
                showError('This photo is ' + formatSize(file.size) + '. The limit is 2 MB. Please choose a smaller photo.');
                return;
            }
            objectUrl = URL.createObjectURL(file);
            img.src = objectUrl;
            info.textContent = file.name + ' \u00b7 ' + formatSize(file.size);
            preview.hidden = false;
        });

        remove.addEventListener('click', function () {
            clear();
            input.focus();
        });

        return { input: input, clear: clear };
    }

    document.querySelectorAll('[data-photo-section]').forEach(function (section) {
        var photo = setUpPhotoSection(section);
        var form = section.closest('form');
        var select = form && form.querySelector('[data-status-select]');
        if (!photo || !select || section.hasAttribute('data-always-required')) {
            return;
        }

        var submit = form.querySelector('[data-submit]');
        var note = section.querySelector('[data-final-note]');

        function sync() {
            var delivering = select.value === 'DELIVERED';
            section.hidden = !delivering;
            photo.input.required = delivering;
            note.hidden = !delivering;
            submit.textContent = delivering ? 'Confirm delivered' : 'Save status';
            if (!delivering) {
                photo.clear();
            }
        }

        select.addEventListener('change', sync);
        sync();
    });

    // Stop a double click from sending the form twice (the server also refuses duplicates).
    document.querySelectorAll('form[data-delivery-form]').forEach(function (form) {
        form.addEventListener('submit', function () {
            var button = form.querySelector('[type=submit]');
            if (button) {
                setTimeout(function () { button.disabled = true; }, 0);
            }
        });
    });
}());
