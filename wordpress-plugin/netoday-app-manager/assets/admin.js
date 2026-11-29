(function () {
    'use strict';

    function byId(id) {
        return document.getElementById(id);
    }

    document.addEventListener('DOMContentLoaded', function () {
        var titleInput = byId('manual_title');
        var bodyInput = byId('manual_body');
        var categorySelect = byId('manual_category');
        var targetModeSelect = byId('manual_target_mode');
        var tokenRow = byId('manual_token_row');
        var postSelect = byId('manual_post_id');
        var urlInput = byId('manual_article_url');

        var previewTitle = byId('netoday-preview-title');
        var previewBody = byId('netoday-preview-body');
        var previewCategory = byId('netoday-preview-category');

        function refreshPreview() {
            if (previewTitle && titleInput) {
                var t = titleInput.value.trim();
                previewTitle.textContent = t || (window.NetodayAppManager && window.NetodayAppManager.defaultTitle) || 'NEToday – Latest Job Update';
            }
            if (previewBody && bodyInput) {
                var b = bodyInput.value.trim();
                previewBody.textContent = b || 'Enter your article headline or job update summary below to preview how it appears on Android.';
            }
            if (previewCategory && categorySelect) {
                var opt = categorySelect.options[categorySelect.selectedIndex];
                previewCategory.textContent = opt ? opt.text : 'NEToday All Updates';
            }
        }

        if (titleInput) titleInput.addEventListener('input', refreshPreview);
        if (bodyInput) bodyInput.addEventListener('input', refreshPreview);
        if (categorySelect) categorySelect.addEventListener('change', refreshPreview);

        if (targetModeSelect && tokenRow) {
            targetModeSelect.addEventListener('change', function () {
                tokenRow.style.display = targetModeSelect.value === 'token' ? 'block' : 'none';
            });
        }

        if (postSelect) {
            postSelect.addEventListener('change', function () {
                var opt = postSelect.options[postSelect.selectedIndex];
                if (!opt || opt.value === '0') return;
                var postTitle = opt.getAttribute('data-title') || '';
                var postUrl = opt.getAttribute('data-url') || '';
                var postCat = opt.getAttribute('data-category') || '';
                if (bodyInput && postTitle) bodyInput.value = postTitle;
                if (urlInput && postUrl) urlInput.value = postUrl;
                if (categorySelect && postCat) categorySelect.value = postCat;
                refreshPreview();
            });
        }

        // Test notification target switcher
        var testTarget = byId('test_target_mode');
        var testTokenRow = byId('test_token_row');
        var testCategoryRow = byId('test_category_row');
        var testTokenInput = byId('test_device_token');
        var testPushCard = byId('netoday-test-push-card');

        function syncTestFields() {
            if (!testTarget || !testTokenRow || !testCategoryRow) return;
            testTokenRow.style.display = testTarget.value === 'token' ? 'block' : 'none';
            testCategoryRow.style.display = testTarget.value === 'category_only' ? 'block' : 'none';
        }

        if (testTarget && testTokenRow && testCategoryRow) {
            testTarget.addEventListener('change', syncTestFields);
            syncTestFields();
        }

        // One-click "Use for Test Push" from Registered Android Devices table
        var useTokenButtons = document.querySelectorAll('.js-netoday-use-device-token');
        if (useTokenButtons.length > 0 && testTarget && testTokenInput) {
            useTokenButtons.forEach(function (btn) {
                btn.addEventListener('click', function () {
                    var token = btn.getAttribute('data-fcm-token') || '';
                    if (!token) return;
                    testTarget.value = 'token';
                    testTokenInput.value = token;
                    syncTestFields();
                    if (testPushCard && typeof testPushCard.scrollIntoView === 'function') {
                        testPushCard.scrollIntoView({ behavior: 'smooth', block: 'center' });
                    }
                    testTokenInput.focus();
                });
            });
        }

        // Live 5-Stage Firebase Connection Diagnostics via AJAX (validate_only: true — zero notifications sent)
        var diagButtons = document.querySelectorAll('.js-netoday-run-diagnostics');
        var connResult = byId('netoday-conn-result');
        var headerBadge = byId('netoday-header-status-badge');
        var diagTimestamp = byId('netoday-diag-timestamp');

        function statusLabel(status) {
            if (status === 'pass') return 'PASS';
            if (status === 'fail') return 'FAILED';
            if (status === 'blocked') return 'BLOCKED';
            return 'PENDING CHECK';
        }

        function updateStagesUI(stages) {
            if (!stages || typeof stages !== 'object') return;
            Object.keys(stages).forEach(function (key) {
                var item = document.querySelector('.netoday-stage-item[data-stage-key="' + key + '"]');
                if (!item) return;
                var info = stages[key] || {};
                var st = info.status || 'pending';
                item.className = 'netoday-stage-item is-' + st;

                var badge = item.querySelector('.netoday-stage-badge');
                if (badge) {
                    badge.className = 'netoday-stage-badge is-' + st;
                    badge.textContent = statusLabel(st);
                }

                var msg = item.querySelector('.netoday-stage-msg');
                if (msg) {
                    msg.textContent = info.message || '';
                }
            });
        }

        function runDiagnostics() {
            if (!window.NetodayAppManager) return;

            var originals = [];
            diagButtons.forEach(function (btn, idx) {
                originals[idx] = btn.textContent;
                btn.disabled = true;
                btn.textContent = 'Running 5-Stage Check…';
            });

            var formData = new FormData();
            formData.append('action', 'netoday_am_test_connection');
            formData.append('nonce', window.NetodayAppManager.testNonce);

            fetch(window.NetodayAppManager.ajaxUrl, {
                method: 'POST',
                credentials: 'same-origin',
                body: formData
            })
                .then(function (resp) { return resp.json(); })
                .then(function (payload) {
                    var data = (payload && payload.data) || {};
                    if (data.stages) {
                        updateStagesUI(data.stages);
                    }
                    if (diagTimestamp && data.checked_at) {
                        diagTimestamp.textContent = ' • Last checked: ' + data.checked_at;
                    }
                    if (connResult) {
                        connResult.style.display = 'block';
                        if (payload && payload.success) {
                            connResult.className = 'netoday-inline-notice is-ok';
                            connResult.textContent = data.message || 'All 5 Firebase connection checks passed.';
                        } else {
                            connResult.className = 'netoday-inline-notice is-err';
                            connResult.textContent = data.message || 'Firebase connection diagnostics failed.';
                        }
                    }
                    if (headerBadge) {
                        if (payload && payload.success) {
                            headerBadge.className = 'netoday-badge netoday-badge-ok';
                            headerBadge.textContent = 'Firebase Connected (5/5)';
                        } else {
                            headerBadge.className = 'netoday-badge netoday-badge-err';
                            headerBadge.textContent = 'Firebase Action Required';
                        }
                    }
                })
                .catch(function (err) {
                    if (connResult) {
                        connResult.style.display = 'block';
                        connResult.className = 'netoday-inline-notice is-err';
                        connResult.textContent = 'Diagnostics request failed: ' + err.message;
                    }
                })
                .finally(function () {
                    diagButtons.forEach(function (btn, idx) {
                        btn.disabled = false;
                        btn.textContent = originals[idx];
                    });
                });
        }

        if (diagButtons.length > 0 && window.NetodayAppManager) {
            diagButtons.forEach(function (btn) {
                btn.addEventListener('click', runDiagnostics);
            });
        }

        refreshPreview();
    });
})();
