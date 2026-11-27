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
        if (testTarget && testTokenRow && testCategoryRow) {
            function syncTestFields() {
                testTokenRow.style.display = testTarget.value === 'token' ? 'block' : 'none';
                testCategoryRow.style.display = testTarget.value === 'category_only' ? 'block' : 'none';
            }
            testTarget.addEventListener('change', syncTestFields);
            syncTestFields();
        }

        // Live Firebase OAuth 2.0 connection verification via AJAX
        var testConnBtn = byId('netoday-test-conn-btn');
        var connResult = byId('netoday-conn-result');
        if (testConnBtn && connResult && window.NetodayAppManager) {
            testConnBtn.addEventListener('click', function () {
                testConnBtn.disabled = true;
                var originalLabel = testConnBtn.textContent;
                testConnBtn.textContent = 'Verifying OAuth 2.0…';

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
                        connResult.style.display = 'block';
                        if (payload && payload.success) {
                            connResult.className = 'netoday-inline-notice is-ok';
                            connResult.textContent = (payload.data && payload.data.message) || 'Firebase connection verified.';
                        } else {
                            connResult.className = 'netoday-inline-notice is-err';
                            connResult.textContent = (payload && payload.data && payload.data.message) || 'Firebase OAuth verification failed.';
                        }
                    })
                    .catch(function (err) {
                        connResult.style.display = 'block';
                        connResult.className = 'netoday-inline-notice is-err';
                        connResult.textContent = 'Connection test request failed: ' + err.message;
                    })
                    .finally(function () {
                        testConnBtn.disabled = false;
                        testConnBtn.textContent = originalLabel;
                    });
            });
        }

        refreshPreview();
    });
})();
