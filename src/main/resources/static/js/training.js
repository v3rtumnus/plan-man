// Training section: exercise search on Programm, auto-submit for switches on Einstellungen.
(function () {
    'use strict';
    var search = document.getElementById('fit-search');
    if (search) {
        search.addEventListener('input', function () {
            var q = search.value.trim().toLowerCase();
            document.querySelectorAll('.fit-rung').forEach(function (r) {
                r.classList.toggle('d-none', q !== '' && r.getAttribute('data-name').indexOf(q) < 0);
            });
            document.querySelectorAll('.fit-ladder').forEach(function (l) {
                var any = l.querySelector('.fit-rung:not(.d-none)') !== null;
                l.classList.toggle('d-none', !any);
                var label = l.previousElementSibling;
                if (label && label.classList.contains('fit-trk')) {
                    label.classList.toggle('d-none', !any);
                }
            });
            document.querySelectorAll('.fit-movement').forEach(function (m) {
                m.classList.toggle('d-none', m.querySelector('.fit-rung:not(.d-none)') === null);
            });
        });
    }
    document.querySelectorAll('[data-autosubmit]').forEach(function (input) {
        input.addEventListener('change', function () {
            input.form.submit();
        });
    });
})();
