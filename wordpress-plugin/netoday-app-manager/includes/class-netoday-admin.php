<?php
/**
 * WordPress Admin Dashboard for NEToday App Manager.
 *
 * Features:
 * - Live Firebase connection status & real OAuth 2.0 connection tester
 * - Automatic notifications ON/OFF, New Publication ON/OFF, Post Update ON/OFF
 * - All 10 notification categories + General public topic configuration
 * - Live Android notification title & body preview
 * - Send Test Notification (General topic, Category topic, or Single Android Device FCM Token)
 * - Manual Send Notification composer (with published post selector)
 * - Notification delivery logs with real HTTP status, FCM message IDs, last timestamp & error reporting
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_Admin {

    public const MENU_SLUG = 'netoday-app-manager';

    public static function init(): void {
        add_action( 'admin_menu', array( __CLASS__, 'register_menu' ) );
        add_action( 'admin_enqueue_scripts', array( __CLASS__, 'enqueue_assets' ) );

        // Authenticated Admin POST handlers (CSRF nonce + manage_options enforced on every handler)
        add_action( 'admin_post_netoday_am_save_settings', array( __CLASS__, 'handle_save_settings' ) );
        add_action( 'admin_post_netoday_am_send_manual', array( __CLASS__, 'handle_send_manual' ) );
        add_action( 'admin_post_netoday_am_send_test', array( __CLASS__, 'handle_send_test' ) );
        add_action( 'admin_post_netoday_am_clear_logs', array( __CLASS__, 'handle_clear_logs' ) );

        // Live AJAX Firebase connection test
        add_action( 'wp_ajax_netoday_am_test_connection', array( __CLASS__, 'ajax_test_connection' ) );
    }

    public static function register_menu(): void {
        add_menu_page(
            'NEToday App Manager',
            'NEToday App',
            'manage_options',
            self::MENU_SLUG,
            array( __CLASS__, 'render_dashboard' ),
            'dashicons-megaphone',
            58
        );
    }

    public static function enqueue_assets( string $hook_suffix ): void {
        if ( 'toplevel_page_' . self::MENU_SLUG !== $hook_suffix ) {
            return;
        }
        wp_enqueue_style(
            'netoday-am-admin',
            NETODAY_AM_PLUGIN_URL . 'assets/admin.css',
            array(),
            NETODAY_AM_VERSION
        );
        wp_enqueue_script(
            'netoday-am-admin',
            NETODAY_AM_PLUGIN_URL . 'assets/admin.js',
            array(),
            NETODAY_AM_VERSION,
            true
        );
        wp_localize_script(
            'netoday-am-admin',
            'NetodayAppManager',
            array(
                'ajaxUrl'      => admin_url( 'admin-ajax.php' ),
                'testNonce'    => wp_create_nonce( 'netoday_am_test_conn_nonce' ),
                'defaultTitle' => (string) ( Netoday_App_Manager::get_settings()['default_title'] ?? NETODAY_AM_DEFAULT_TITLE ),
            )
        );
    }

    public static function ajax_test_connection(): void {
        check_ajax_referer( 'netoday_am_test_conn_nonce', 'nonce' );
        if ( ! current_user_can( 'manage_options' ) ) {
            wp_send_json_error( array( 'message' => 'Insufficient permissions.' ), 403 );
        }

        $result = Netoday_FCM_Client::run_full_diagnostics();
        if ( ! empty( $result['connected'] ) ) {
            wp_send_json_success( $result );
        } else {
            wp_send_json_error( $result, 400 );
        }
    }

    public static function handle_save_settings(): void {
        if ( ! current_user_can( 'manage_options' ) ) {
            wp_die( esc_html__( 'Unauthorized access.', 'netoday-app-manager' ), 403 );
        }
        check_admin_referer( 'netoday_am_save_settings_action', 'netoday_am_settings_nonce' );

        $current = Netoday_App_Manager::get_settings();

        $project_id = isset( $_POST['firebase_project_id'] )
            ? Netoday_App_Manager::normalize_config_string( sanitize_text_field( wp_unslash( $_POST['firebase_project_id'] ) ) )
            : $current['firebase_project_id'];
        $sa_path = isset( $_POST['service_account_path'] )
            ? Netoday_App_Manager::normalize_filesystem_path( sanitize_text_field( wp_unslash( $_POST['service_account_path'] ) ) )
            : $current['service_account_path'];

        $default_title = isset( $_POST['default_title'] )
            ? mb_substr( trim( sanitize_text_field( wp_unslash( $_POST['default_title'] ) ) ), 0, 120 )
            : NETODAY_AM_DEFAULT_TITLE;
        if ( '' === $default_title ) {
            $default_title = NETODAY_AM_DEFAULT_TITLE;
        }

        $body_source = isset( $_POST['body_source'] ) ? sanitize_key( wp_unslash( $_POST['body_source'] ) ) : 'post_title';
        if ( ! in_array( $body_source, array( 'post_title', 'excerpt' ), true ) ) {
            $body_source = 'post_title';
        }

        $audience_mode = isset( $_POST['audience_mode'] ) ? sanitize_key( wp_unslash( $_POST['audience_mode'] ) ) : 'general_and_category';
        if ( ! in_array( $audience_mode, array( 'general_and_category', 'general_only', 'category_only' ), true ) ) {
            $audience_mode = 'general_and_category';
        }

        $default_category = isset( $_POST['default_category'] ) ? sanitize_key( wp_unslash( $_POST['default_category'] ) ) : 'all_india_govt_jobs';
        if ( ! array_key_exists( $default_category, Netoday_Categories::category_topics() ) ) {
            $default_category = 'all_india_govt_jobs';
        }

        $allowed_cat_keys   = array_keys( Netoday_Categories::category_topics() );
        $posted_categories  = isset( $_POST['enabled_categories'] ) && is_array( $_POST['enabled_categories'] )
            ? array_map( 'sanitize_key', wp_unslash( $_POST['enabled_categories'] ) )
            : array();
        $enabled_categories = array_values( array_intersect( $allowed_cat_keys, $posted_categories ) );

        $updated = array(
            'firebase_project_id'     => $project_id,
            'service_account_path'    => $sa_path,
            'auto_enabled'            => isset( $_POST['auto_enabled'] ) ? 1 : 0,
            'new_post_enabled'        => isset( $_POST['new_post_enabled'] ) ? 1 : 0,
            'post_update_enabled'     => isset( $_POST['post_update_enabled'] ) ? 1 : 0,
            'default_title'           => $default_title,
            'body_source'             => $body_source,
            'audience_mode'           => $audience_mode,
            'default_category'        => $default_category,
            'enabled_categories'      => $enabled_categories,
            'update_cooldown_minutes' => max( 0, min( 1440, absint( $_POST['update_cooldown_minutes'] ?? 15 ) ) ),
            'log_retention_days'      => max( 1, min( 365, absint( $_POST['log_retention_days'] ?? 30 ) ) ),
        );

        update_option( NETODAY_AM_OPTION_KEY, $updated, false );
        Netoday_FCM_Client::clear_token_cache();

        self::redirect_with_notice( 'success', 'NEToday App Manager settings saved.' );
    }

    public static function handle_send_test(): void {
        if ( ! current_user_can( 'manage_options' ) ) {
            wp_die( esc_html__( 'Unauthorized access.', 'netoday-app-manager' ), 403 );
        }
        check_admin_referer( 'netoday_am_send_test_action', 'netoday_am_test_nonce' );

        $target_mode  = isset( $_POST['test_target_mode'] ) ? sanitize_key( wp_unslash( $_POST['test_target_mode'] ) ) : 'general_only';
        $category     = isset( $_POST['test_category'] ) ? Netoday_Categories::normalize_topic( (string) wp_unslash( $_POST['test_category'] ) ) : Netoday_Categories::GENERAL_TOPIC;
        $device_token = isset( $_POST['test_device_token'] ) ? trim( sanitize_text_field( wp_unslash( $_POST['test_device_token'] ) ) ) : '';
        $post_id      = absint( $_POST['test_post_id'] ?? 0 );

        $article_url = 'https://netoday.in/';
        $body        = 'Test push delivered from NEToday WordPress Admin at ' . gmdate( 'H:i:s \U\T\C' ) . '. Tap to verify deep linking.';

        if ( $post_id > 0 ) {
            $post = get_post( $post_id );
            if ( $post instanceof WP_Post && 'publish' === $post->post_status ) {
                $permalink   = get_permalink( $post->ID );
                $article_url = $permalink ? (string) $permalink : 'https://netoday.in/';
                $body        = html_entity_decode( wp_strip_all_tags( get_the_title( $post ) ), ENT_QUOTES, 'UTF-8' );
            } else {
                $post_id = 0;
            }
        }

        if ( ! in_array( $target_mode, array( 'general_only', 'category_only', 'token' ), true ) ) {
            $target_mode = 'general_only';
        }

        $result = Netoday_FCM_Client::send_notification(
            array(
                'post_id'           => $post_id,
                'article_url'       => $article_url,
                'notification_type' => 'test',
                'category'          => $category,
                'title'             => NETODAY_AM_DEFAULT_TITLE,
                'body'              => $body,
                'timestamp'         => (string) time(),
                'target_mode'       => $target_mode,
                'device_token'      => $device_token,
            )
        );

        if ( ! empty( $result['success'] ) ) {
            self::redirect_with_notice(
                'success',
                sprintf( 'Test notification sent via FCM HTTP v1! Message ID: %s (HTTP %d)', $result['fcm_message_id'], $result['http_code'] )
            );
        }

        self::redirect_with_notice(
            'error',
            sprintf( 'Test notification FAILED (HTTP %d): %s', (int) $result['http_code'], (string) $result['error'] )
        );
    }

    public static function handle_send_manual(): void {
        if ( ! current_user_can( 'manage_options' ) ) {
            wp_die( esc_html__( 'Unauthorized access.', 'netoday-app-manager' ), 403 );
        }
        check_admin_referer( 'netoday_am_send_manual_action', 'netoday_am_manual_nonce' );

        $title        = isset( $_POST['manual_title'] ) ? mb_substr( trim( sanitize_text_field( wp_unslash( $_POST['manual_title'] ) ) ), 0, 120 ) : NETODAY_AM_DEFAULT_TITLE;
        $body         = isset( $_POST['manual_body'] ) ? mb_substr( trim( sanitize_textarea_field( wp_unslash( $_POST['manual_body'] ) ) ), 0, 240 ) : '';
        $category     = isset( $_POST['manual_category'] ) ? Netoday_Categories::normalize_topic( (string) wp_unslash( $_POST['manual_category'] ) ) : Netoday_Categories::GENERAL_TOPIC;
        $target_mode  = isset( $_POST['manual_target_mode'] ) ? sanitize_key( wp_unslash( $_POST['manual_target_mode'] ) ) : 'general_and_category';
        $device_token = isset( $_POST['manual_device_token'] ) ? trim( sanitize_text_field( wp_unslash( $_POST['manual_device_token'] ) ) ) : '';
        $post_id      = absint( $_POST['manual_post_id'] ?? 0 );
        $article_url  = isset( $_POST['manual_article_url'] ) ? esc_url_raw( wp_unslash( $_POST['manual_article_url'] ) ) : '';
        $image_url    = '';

        if ( $post_id > 0 ) {
            $post = get_post( $post_id );
            if ( $post instanceof WP_Post && 'publish' === $post->post_status ) {
                if ( '' === $article_url ) {
                    $article_url = (string) get_permalink( $post->ID );
                }
                if ( '' === $body ) {
                    $body = html_entity_decode( wp_strip_all_tags( get_the_title( $post ) ), ENT_QUOTES, 'UTF-8' );
                }
                $thumb     = get_the_post_thumbnail_url( $post->ID, 'medium_large' );
                $image_url = $thumb ? (string) $thumb : '';
            }
        }

        if ( '' === $article_url ) {
            $article_url = 'https://netoday.in/';
        }
        if ( '' === $body ) {
            self::redirect_with_notice( 'error', 'Notification body is required before sending a manual alert.' );
        }
        if ( ! in_array( $target_mode, array( 'general_and_category', 'general_only', 'category_only', 'token' ), true ) ) {
            $target_mode = 'general_and_category';
        }

        $result = Netoday_FCM_Client::send_notification(
            array(
                'post_id'           => $post_id,
                'article_url'       => $article_url,
                'notification_type' => 'manual',
                'category'          => $category,
                'title'             => '' !== $title ? $title : NETODAY_AM_DEFAULT_TITLE,
                'body'              => $body,
                'image_url'         => $image_url,
                'timestamp'         => (string) time(),
                'target_mode'       => $target_mode,
                'device_token'      => $device_token,
            )
        );

        if ( ! empty( $result['success'] ) ) {
            self::redirect_with_notice(
                'success',
                sprintf( 'Manual notification delivered! FCM Message ID: %s (HTTP %d)', $result['fcm_message_id'], $result['http_code'] )
            );
        }

        self::redirect_with_notice(
            'error',
            sprintf( 'Manual notification FAILED (HTTP %d): %s', (int) $result['http_code'], (string) $result['error'] )
        );
    }

    public static function handle_clear_logs(): void {
        if ( ! current_user_can( 'manage_options' ) ) {
            wp_die( esc_html__( 'Unauthorized access.', 'netoday-app-manager' ), 403 );
        }
        check_admin_referer( 'netoday_am_clear_logs_action', 'netoday_am_clear_nonce' );
        Netoday_Logger::clear_logs();
        self::redirect_with_notice( 'success', 'Notification delivery logs cleared.' );
    }

    private static function redirect_with_notice( string $type, string $message ): void {
        set_transient(
            'netoday_am_flash_' . get_current_user_id(),
            array(
                'type'    => 'success' === $type ? 'success' : 'error',
                'message' => $message,
            ),
            60
        );
        wp_safe_redirect( admin_url( 'admin.php?page=' . self::MENU_SLUG ) );
        exit;
    }

    public static function render_dashboard(): void {
        if ( ! current_user_can( 'manage_options' ) ) {
            return;
        }

        $settings       = Netoday_App_Manager::get_settings();
        $config_status  = Netoday_FCM_Client::inspect_configuration();
        $stats          = Netoday_Logger::get_summary_stats();
        $active_devices = Netoday_Device_Registry::get_active_count();
        $total_devices  = Netoday_Device_Registry::get_total_count();
        $recent_devices = Netoday_Device_Registry::get_recent_devices( 20 );
        $status_filter  = isset( $_GET['log_status'] ) ? sanitize_key( wp_unslash( $_GET['log_status'] ) ) : 'all';
        $logs           = Netoday_Logger::get_logs( 40, 0, $status_filter );

        $flash_key = 'netoday_am_flash_' . get_current_user_id();
        $flash     = get_transient( $flash_key );
        if ( false !== $flash ) {
            delete_transient( $flash_key );
        }

        $recent_posts = get_posts(
            array(
                'post_type'      => 'post',
                'post_status'    => 'publish',
                'posts_per_page' => 25,
                'orderby'        => 'date',
                'order'          => 'DESC',
            )
        );
        ?>
        <div class="wrap netoday-am-wrap">
            <div class="netoday-am-header">
                <div>
                    <h1>NEToday App Manager</h1>
                    <p class="subtitle">Firebase Cloud Messaging (HTTP v1) Push Notification Control Center for <code>in.netoday.app</code></p>
                </div>
                <div class="netoday-am-header-badges">
                    <span id="netoday-header-status-badge" class="netoday-badge <?php echo $config_status['ready'] ? 'netoday-badge-ok' : 'netoday-badge-err'; ?>">
                        <?php echo $config_status['ready'] ? 'Local Credentials Ready' : 'Firebase Action Required'; ?>
                    </span>
                    <button type="button" id="netoday-test-conn-btn" class="button button-primary js-netoday-run-diagnostics">
                        Run 5-Stage Firebase Diagnostics
                    </button>
                </div>
            </div>

            <div id="netoday-conn-result" class="netoday-inline-notice" style="display:none;"></div>

            <?php if ( is_array( $flash ) && ! empty( $flash['message'] ) ) : ?>
                <div class="notice notice-<?php echo 'success' === $flash['type'] ? 'success' : 'error'; ?> is-dismissible">
                    <p><strong><?php echo esc_html( (string) $flash['message'] ); ?></strong></p>
                </div>
            <?php endif; ?>

            <?php foreach ( $config_status['issues'] as $issue ) : ?>
                <div class="notice notice-error"><p><strong>Configuration Error:</strong> <?php echo esc_html( $issue ); ?></p></div>
            <?php endforeach; ?>
            <?php foreach ( $config_status['warnings'] as $warning ) : ?>
                <div class="notice notice-warning"><p><strong>Security Warning:</strong> <?php echo esc_html( $warning ); ?></p></div>
            <?php endforeach; ?>

            <!-- 5-Stage Firebase Connection Status & Live Dry-Run Diagnostics -->
            <div class="netoday-card netoday-diag-card">
                <div class="netoday-diag-header">
                    <div>
                        <h2>Firebase Connection Status &amp; 5-Stage Diagnostics</h2>
                        <p class="netoday-diag-meta">
                            Project source: <strong><?php echo esc_html( (string) ( $config_status['project_source'] ?? 'missing' ) ); ?></strong>
                            &bull; Credentials source: <strong><?php echo esc_html( (string) $config_status['sa_source'] ); ?></strong>
                            &bull; PHP OpenSSL: <strong><?php echo ! empty( $config_status['openssl_ok'] ) ? 'Enabled' : 'Missing'; ?></strong>
                            &bull; <code>open_basedir</code>: <strong><?php echo ! empty( $config_status['open_basedir_active'] ) ? 'Active' : 'Unrestricted'; ?></strong>
                            <span id="netoday-diag-timestamp"></span>
                        </p>
                    </div>
                    <button type="button" id="netoday-diag-btn" class="button button-secondary js-netoday-run-diagnostics">
                        Verify Connection (No Push Sent)
                    </button>
                </div>

                <div class="netoday-stages-grid" id="netoday-stages-grid">
                    <?php
                    $stage_order = array(
                        'credentials_detected' => '1. Credentials Detected',
                        'json_validated'       => '2. JSON Validation',
                        'project_verified'     => '3. Project ID Verified',
                        'oauth_authenticated'  => '4. OAuth 2.0 Auth',
                        'fcm_api_connected'    => '5. FCM HTTP v1 API',
                    );
                    $stages_data = is_array( $config_status['stages'] ?? null ) ? $config_status['stages'] : array();
                    foreach ( $stage_order as $stage_key => $stage_heading ) :
                        $stage   = $stages_data[ $stage_key ] ?? array(
                            'status'  => 'pending',
                            'message' => 'Not evaluated yet.',
                        );
                        $st      = (string) ( $stage['status'] ?? 'pending' );
                        $st_msg  = (string) ( $stage['message'] ?? '' );
                        $st_text = 'pass' === $st ? 'PASS' : ( 'fail' === $st ? 'FAILED' : ( 'blocked' === $st ? 'BLOCKED' : 'PENDING CHECK' ) );
                        ?>
                        <div class="netoday-stage-item is-<?php echo esc_attr( $st ); ?>" data-stage-key="<?php echo esc_attr( $stage_key ); ?>">
                            <div class="netoday-stage-top">
                                <span class="netoday-stage-title"><?php echo esc_html( $stage_heading ); ?></span>
                                <span class="netoday-stage-badge is-<?php echo esc_attr( $st ); ?>"><?php echo esc_html( $st_text ); ?></span>
                            </div>
                            <p class="netoday-stage-msg"><?php echo esc_html( $st_msg ); ?></p>
                        </div>
                    <?php endforeach; ?>
                </div>
            </div>

            <!-- KPI Summary Row -->
            <div class="netoday-kpi-grid">
                <div class="netoday-kpi-card">
                    <span class="kpi-label">Firebase Project</span>
                    <strong class="kpi-value"><?php echo esc_html( $config_status['project_id'] ?: 'Not Set' ); ?></strong>
                    <span class="kpi-sub">Credentials: <?php echo esc_html( $config_status['sa_source'] ); ?> &bull; OpenSSL: <?php echo $config_status['openssl_ok'] ? 'OK' : 'Missing'; ?></span>
                </div>
                <div class="netoday-kpi-card">
                    <span class="kpi-label">Last Delivered Alert</span>
                    <strong class="kpi-value">
                        <?php echo ! empty( $stats['last_success']->created_at ) ? esc_html( $stats['last_success']->created_at . ' UTC' ) : 'None yet'; ?>
                    </strong>
                    <span class="kpi-sub">
                        <?php echo ! empty( $stats['last_success']->fcm_message_id ) ? esc_html( basename( (string) $stats['last_success']->fcm_message_id ) ) : 'Send a test push to verify'; ?>
                    </span>
                </div>
                <div class="netoday-kpi-card">
                    <span class="kpi-label">Registered Android Devices</span>
                    <strong class="kpi-value"><?php echo (int) $active_devices; ?> Active</strong>
                    <span class="kpi-sub">Total stored: <?php echo (int) $total_devices; ?> &bull; Topic: <code><?php echo esc_html( Netoday_Categories::GENERAL_TOPIC ); ?></code></span>
                </div>
                <div class="netoday-kpi-card">
                    <span class="kpi-label">Deliveries Logged</span>
                    <strong class="kpi-value"><?php echo (int) $stats['success']; ?> OK / <?php echo (int) $stats['failed']; ?> Failed</strong>
                    <span class="kpi-sub">Total attempts: <?php echo (int) $stats['total']; ?></span>
                </div>
                <div class="netoday-kpi-card">
                    <span class="kpi-label">Latest Error Report</span>
                    <strong class="kpi-value <?php echo ! empty( $stats['last_error'] ) ? 'text-err' : 'text-ok'; ?>">
                        <?php echo ! empty( $stats['last_error'] ) ? 'HTTP ' . (int) $stats['last_error']->http_code : 'No Errors'; ?>
                    </strong>
                    <span class="kpi-sub">
                        <?php echo ! empty( $stats['last_error']->error_message ) ? esc_html( mb_substr( (string) $stats['last_error']->error_message, 0, 72 ) ) : 'All logged FCM pushes succeeded'; ?>
                    </span>
                </div>
            </div>

            <div class="netoday-main-grid">
                <!-- Left Column: Automatic Settings & Firebase Config -->
                <div class="netoday-card">
                    <h2>Automatic Notification &amp; Firebase Settings</h2>
                    <form method="post" action="<?php echo esc_url( admin_url( 'admin-post.php' ) ); ?>">
                        <input type="hidden" name="action" value="netoday_am_save_settings" />
                        <?php wp_nonce_field( 'netoday_am_save_settings_action', 'netoday_am_settings_nonce' ); ?>

                        <table class="form-table netoday-form-table">
                            <tr>
                                <th scope="row">Automatic Notifications</th>
                                <td>
                                    <label class="netoday-toggle">
                                        <input type="checkbox" name="auto_enabled" value="1" <?php checked( ! empty( $settings['auto_enabled'] ) ); ?> />
                                        <span><strong>Master Switch: Enable automatic push notifications</strong></span>
                                    </label>
                                    <p class="description">Turn OFF to pause all automatic publish/update pushes while keeping manual &amp; test tools available.</p>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row">New Post Publication</th>
                                <td>
                                    <label class="netoday-toggle">
                                        <input type="checkbox" name="new_post_enabled" value="1" <?php checked( ! empty( $settings['new_post_enabled'] ) ); ?> />
                                        <span>Send automatically when a draft or scheduled post becomes published</span>
                                    </label>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row">Published Post Updates</th>
                                <td>
                                    <label class="netoday-toggle">
                                        <input type="checkbox" name="post_update_enabled" value="1" <?php checked( ! empty( $settings['post_update_enabled'] ) ); ?> />
                                        <span>Send automatically when an already published post has meaningful edits</span>
                                    </label>
                                    <p class="description">Compares title, content, excerpt, categories, featured image &amp; metadata. Ignores autosaves, revisions, drafts, and unchanged saves.</p>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="default_title">Default Notification Title</label></th>
                                <td>
                                    <input type="text" id="default_title" name="default_title" class="regular-text" maxlength="120" value="<?php echo esc_attr( (string) $settings['default_title'] ); ?>" />
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="body_source">Default Notification Body</label></th>
                                <td>
                                    <select id="body_source" name="body_source">
                                        <option value="post_title" <?php selected( $settings['body_source'], 'post_title' ); ?>>Published Article Title (Recommended)</option>
                                        <option value="excerpt" <?php selected( $settings['body_source'], 'excerpt' ); ?>>Article Excerpt / Summary</option>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="audience_mode">Audience Targeting Mode</label></th>
                                <td>
                                    <select id="audience_mode" name="audience_mode">
                                        <option value="general_and_category" <?php selected( $settings['audience_mode'], 'general_and_category' ); ?>>General (netoday-all-updates) + Category Topic via FCM Condition (Zero Duplicates — Recommended)</option>
                                        <option value="general_only" <?php selected( $settings['audience_mode'], 'general_only' ); ?>>General Topic Only (netoday-all-updates)</option>
                                        <option value="category_only" <?php selected( $settings['audience_mode'], 'category_only' ); ?>>Specific Category Topic Only</option>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="default_category">Fallback Category</label></th>
                                <td>
                                    <select id="default_category" name="default_category">
                                        <?php foreach ( Netoday_Categories::category_topics() as $key => $meta ) : ?>
                                            <option value="<?php echo esc_attr( $key ); ?>" <?php selected( $settings['default_category'], $key ); ?>>
                                                <?php echo esc_html( $meta['label'] ); ?> (<?php echo esc_html( $key ); ?>)
                                            </option>
                                        <?php endforeach; ?>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row">Enabled Auto Categories</th>
                                <td>
                                    <div class="netoday-cat-grid">
                                        <?php
                                        $enabled_cats = is_array( $settings['enabled_categories'] ) ? $settings['enabled_categories'] : array();
                                        foreach ( Netoday_Categories::category_topics() as $key => $meta ) :
                                            ?>
                                            <label>
                                                <input type="checkbox" name="enabled_categories[]" value="<?php echo esc_attr( $key ); ?>" <?php checked( in_array( $key, $enabled_cats, true ) ); ?> />
                                                <?php echo esc_html( $meta['label'] ); ?>
                                            </label>
                                        <?php endforeach; ?>
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="update_cooldown_minutes">Update Cooldown (Minutes)</label></th>
                                <td>
                                    <input type="number" id="update_cooldown_minutes" name="update_cooldown_minutes" min="0" max="1440" value="<?php echo (int) $settings['update_cooldown_minutes']; ?>" class="small-text" />
                                    <span class="description">Minimum wait before sending another automatic update alert for the same post &amp; content.</span>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="firebase_project_id">Firebase Project ID</label></th>
                                <td>
                                    <input
                                        type="text"
                                        id="firebase_project_id"
                                        name="firebase_project_id"
                                        class="regular-text"
                                        value="<?php echo esc_attr( Netoday_App_Manager::get_project_id() ); ?>"
                                        <?php echo defined( 'NETODAY_FIREBASE_PROJECT_ID' ) ? 'readonly' : ''; ?>
                                    />
                                    <?php if ( defined( 'NETODAY_FIREBASE_PROJECT_ID' ) ) : ?>
                                        <p class="description">Locked via <code>NETODAY_FIREBASE_PROJECT_ID</code> in <code>wp-config.php</code>.</p>
                                    <?php endif; ?>
                                </td>
                            </tr>
                            <tr>
                                <th scope="row"><label for="service_account_path">Service Account JSON Path</label></th>
                                <td>
                                    <input
                                        type="text"
                                        id="service_account_path"
                                        name="service_account_path"
                                        class="large-text"
                                        placeholder="/home/YOUR_HOSTINGER_USER/secure_keys/firebase-service-account.json"
                                        value="<?php echo esc_attr( Netoday_App_Manager::get_service_account_path() ); ?>"
                                        <?php echo defined( 'NETODAY_FIREBASE_SA_PATH' ) ? 'readonly' : ''; ?>
                                    />
                                    <p class="description">
                                        Store your Firebase Service Account JSON <strong>outside</strong> <code>public_html</code> with <code>chmod 600</code>.
                                        Defining <code>NETODAY_FIREBASE_SA_PATH</code> in <code>wp-config.php</code> is recommended.
                                    </p>
                                </td>
                            </tr>
                        </table>

                        <p class="submit">
                            <button type="submit" class="button button-primary button-large">Save Settings</button>
                        </p>
                    </form>
                </div>

                <!-- Right Column: Live Preview, Manual Composer & Test Push -->
                <div class="netoday-right-col">
                    <!-- Live Android Notification Preview + Manual Composer -->
                    <div class="netoday-card">
                        <h2>Manual Notification Composer &amp; Live Preview</h2>

                        <!-- Live Android Notification Preview -->
                        <div class="netoday-preview-box">
                            <div class="netoday-preview-top">
                                <span class="netoday-preview-app">NEToday</span>
                                <span class="netoday-preview-dot">&bull;</span>
                                <span id="netoday-preview-category" class="netoday-preview-cat">NEToday All Updates</span>
                                <span class="netoday-preview-time">now</span>
                            </div>
                            <div id="netoday-preview-title" class="netoday-preview-title">
                                <?php echo esc_html( (string) $settings['default_title'] ); ?>
                            </div>
                            <div id="netoday-preview-body" class="netoday-preview-body">
                                Enter your article headline or job update summary below to preview how it appears on Android.
                            </div>
                        </div>

                        <form method="post" action="<?php echo esc_url( admin_url( 'admin-post.php' ) ); ?>" class="netoday-composer-form">
                            <input type="hidden" name="action" value="netoday_am_send_manual" />
                            <?php wp_nonce_field( 'netoday_am_send_manual_action', 'netoday_am_manual_nonce' ); ?>

                            <p>
                                <label for="manual_post_id"><strong>Link Published WordPress Post (Optional)</strong></label><br />
                                <select id="manual_post_id" name="manual_post_id" class="widefat">
                                    <option value="0">— None / Custom URL —</option>
                                    <?php foreach ( $recent_posts as $rp ) : ?>
                                        <option
                                            value="<?php echo (int) $rp->ID; ?>"
                                            data-title="<?php echo esc_attr( html_entity_decode( wp_strip_all_tags( get_the_title( $rp ) ), ENT_QUOTES, 'UTF-8' ) ); ?>"
                                            data-url="<?php echo esc_attr( (string) get_permalink( $rp->ID ) ); ?>"
                                            data-category="<?php echo esc_attr( Netoday_Categories::detect_category_for_post( $rp ) ); ?>"
                                        >
                                            #<?php echo (int) $rp->ID; ?> — <?php echo esc_html( mb_substr( get_the_title( $rp ), 0, 80 ) ); ?>
                                        </option>
                                    <?php endforeach; ?>
                                </select>
                            </p>

                            <p>
                                <label for="manual_title"><strong>Notification Title</strong></label><br />
                                <input type="text" id="manual_title" name="manual_title" class="widefat" maxlength="120" value="<?php echo esc_attr( (string) $settings['default_title'] ); ?>" required />
                            </p>

                            <p>
                                <label for="manual_body"><strong>Notification Body</strong></label><br />
                                <textarea id="manual_body" name="manual_body" rows="3" class="widefat" maxlength="240" placeholder="Example: TPSC Combined Competitive Exam 2026 Notification Released – Apply Online" required></textarea>
                            </p>

                            <div class="netoday-two-col">
                                <p>
                                    <label for="manual_category"><strong>Category Topic</strong></label><br />
                                    <select id="manual_category" name="manual_category" class="widefat">
                                        <?php foreach ( Netoday_Categories::all_topic_labels() as $key => $label ) : ?>
                                            <option value="<?php echo esc_attr( $key ); ?>"><?php echo esc_html( $label ); ?></option>
                                        <?php endforeach; ?>
                                    </select>
                                </p>
                                <p>
                                    <label for="manual_target_mode"><strong>Audience Delivery</strong></label><br />
                                    <select id="manual_target_mode" name="manual_target_mode" class="widefat">
                                        <option value="general_and_category">General + Category (Condition)</option>
                                        <option value="general_only">General Topic (netoday-all-updates)</option>
                                        <option value="category_only">Selected Category Only</option>
                                        <option value="token">Single Device FCM Token</option>
                                    </select>
                                </p>
                            </div>

                            <p id="manual_token_row" style="display:none;">
                                <label for="manual_device_token"><strong>Android Device FCM Token</strong></label><br />
                                <input type="text" id="manual_device_token" name="manual_device_token" class="widefat" placeholder="Paste token from NEToday Android App -> Profile -> Copy" />
                            </p>

                            <p>
                                <label for="manual_article_url"><strong>Article URL (https://netoday.in/...)</strong></label><br />
                                <input type="url" id="manual_article_url" name="manual_article_url" class="widefat" placeholder="https://netoday.in/..." />
                            </p>

                            <p>
                                <button type="submit" class="button button-primary button-large" onclick="return confirm('Send this live push notification via Firebase Cloud Messaging now?');">
                                    Send Manual Notification
                                </button>
                            </p>
                        </form>
                    </div>

                    <!-- Quick Test Notification Tool -->
                    <div class="netoday-card" id="netoday-test-push-card">
                        <h2>Send Test Notification</h2>
                        <p class="description">Send a live FCM HTTP v1 test push to verify your Android device receives it in both foreground &amp; background and deep-links cleanly.</p>
                        <form method="post" action="<?php echo esc_url( admin_url( 'admin-post.php' ) ); ?>">
                            <input type="hidden" name="action" value="netoday_am_send_test" />
                            <?php wp_nonce_field( 'netoday_am_send_test_action', 'netoday_am_test_nonce' ); ?>

                            <p>
                                <label for="test_target_mode"><strong>Test Target</strong></label><br />
                                <select id="test_target_mode" name="test_target_mode" class="widefat">
                                    <option value="token">Single Android Device Token (Recommended for Safe Testing)</option>
                                    <option value="general_only">General Public Topic (netoday-all-updates)</option>
                                    <option value="category_only">Specific Category Topic</option>
                                </select>
                            </p>

                            <p id="test_token_row">
                                <label for="test_device_token"><strong>Device FCM Token</strong></label><br />
                                <input type="text" id="test_device_token" name="test_device_token" class="widefat" placeholder="Copy from NEToday Android App -> Profile -> Push Alerts -> Copy" />
                            </p>

                            <p id="test_category_row" style="display:none;">
                                <label for="test_category"><strong>Test Category Topic</strong></label><br />
                                <select id="test_category" name="test_category" class="widefat">
                                    <?php foreach ( Netoday_Categories::category_topics() as $key => $meta ) : ?>
                                        <option value="<?php echo esc_attr( $key ); ?>"><?php echo esc_html( $meta['label'] ); ?></option>
                                    <?php endforeach; ?>
                                </select>
                            </p>

                            <p>
                                <label for="test_post_id"><strong>Optional Post for Deep-Link Tap Test</strong></label><br />
                                <select id="test_post_id" name="test_post_id" class="widefat">
                                    <option value="0">— Generic Test Message (Opens App Home) —</option>
                                    <?php foreach ( array_slice( $recent_posts, 0, 10 ) as $rp ) : ?>
                                        <option value="<?php echo (int) $rp->ID; ?>">
                                            #<?php echo (int) $rp->ID; ?> — <?php echo esc_html( mb_substr( get_the_title( $rp ), 0, 75 ) ); ?>
                                        </option>
                                    <?php endforeach; ?>
                                </select>
                            </p>

                            <p>
                                <button type="submit" class="button button-secondary button-large">
                                    Send Test Notification
                                </button>
                            </p>
                        </form>
                    </div>
                </div>
            </div>

            <!-- Registered Android Devices -->
            <div class="netoday-card netoday-logs-card">
                <div class="netoday-logs-header">
                    <div>
                        <h2>Registered Android Devices (<?php echo (int) $active_devices; ?> Active / <?php echo (int) $total_devices; ?> Total)</h2>
                        <p class="description" style="margin:4px 0 0;">
                            Automatic registration endpoint: <code>POST <?php echo esc_html( rest_url( 'netoday/v1/devices/register' ) ); ?></code>
                            &bull; General public topic: <code><?php echo esc_html( Netoday_Categories::GENERAL_TOPIC ); ?></code>
                        </p>
                    </div>
                </div>

                <?php if ( empty( $recent_devices ) ) : ?>
                    <p class="description">No Android devices have registered yet. Open the NEToday Android app to automatically register its real FCM token without requiring login.</p>
                <?php else : ?>
                    <div class="netoday-table-scroll">
                        <table class="widefat striped">
                            <thead>
                                <tr>
                                    <th>Device ID</th>
                                    <th>Platform</th>
                                    <th>App Version</th>
                                    <th>FCM Token Preview</th>
                                    <th>Registered At (UTC)</th>
                                    <th>Updated At (UTC)</th>
                                    <th>Status</th>
                                    <th>Action</th>
                                </tr>
                            </thead>
                            <tbody>
                                <?php foreach ( $recent_devices as $dev ) : ?>
                                    <?php
                                    $dev_token   = (string) $dev->fcm_token;
                                    $dev_preview = strlen( $dev_token ) > 26
                                        ? substr( $dev_token, 0, 16 ) . '…' . substr( $dev_token, -8 )
                                        : $dev_token;
                                    $dev_active  = ! empty( $dev->is_active );
                                    ?>
                                    <tr>
                                        <td><code><?php echo esc_html( (string) $dev->device_id ); ?></code></td>
                                        <td><span class="netoday-pill"><?php echo esc_html( strtoupper( (string) $dev->platform ) ); ?></span></td>
                                        <td><?php echo esc_html( (string) $dev->app_version ); ?></td>
                                        <td><code><?php echo esc_html( $dev_preview ); ?></code></td>
                                        <td><code><?php echo esc_html( (string) $dev->registered_at ); ?></code></td>
                                        <td><code><?php echo esc_html( (string) $dev->updated_at ); ?></code></td>
                                        <td>
                                            <span class="netoday-badge <?php echo $dev_active ? 'netoday-badge-ok' : 'netoday-badge-err'; ?>">
                                                <?php echo $dev_active ? 'Active' : 'Inactive'; ?>
                                            </span>
                                        </td>
                                        <td>
                                            <?php if ( $dev_active ) : ?>
                                                <button
                                                    type="button"
                                                    class="button button-small js-netoday-use-device-token"
                                                    data-fcm-token="<?php echo esc_attr( $dev_token ); ?>"
                                                >
                                                    Use for Test Push
                                                </button>
                                            <?php else : ?>
                                                <span class="description">Unregistered</span>
                                            <?php endif; ?>
                                        </td>
                                    </tr>
                                <?php endforeach; ?>
                            </tbody>
                        </table>
                    </div>
                <?php endif; ?>
            </div>

            <!-- Notification Delivery Logs -->
            <div class="netoday-card netoday-logs-card">
                <div class="netoday-logs-header">
                    <h2>Notification Delivery Logs (Real FCM Responses)</h2>
                    <div class="netoday-logs-actions">
                        <a href="<?php echo esc_url( admin_url( 'admin.php?page=' . self::MENU_SLUG . '&log_status=all' ) ); ?>" class="button <?php echo 'all' === $status_filter ? 'button-primary' : ''; ?>">All</a>
                        <a href="<?php echo esc_url( admin_url( 'admin.php?page=' . self::MENU_SLUG . '&log_status=success' ) ); ?>" class="button <?php echo 'success' === $status_filter ? 'button-primary' : ''; ?>">Success</a>
                        <a href="<?php echo esc_url( admin_url( 'admin.php?page=' . self::MENU_SLUG . '&log_status=failed' ) ); ?>" class="button <?php echo 'failed' === $status_filter ? 'button-primary' : ''; ?>">Failed</a>

                        <form method="post" action="<?php echo esc_url( admin_url( 'admin-post.php' ) ); ?>" style="display:inline-block;margin-left:8px;">
                            <input type="hidden" name="action" value="netoday_am_clear_logs" />
                            <?php wp_nonce_field( 'netoday_am_clear_logs_action', 'netoday_am_clear_nonce' ); ?>
                            <button type="submit" class="button" onclick="return confirm('Clear all notification delivery logs?');">Clear Logs</button>
                        </form>
                    </div>
                </div>

                <?php if ( empty( $logs ) ) : ?>
                    <p class="description">No push notifications have been sent yet. Send a test notification above or publish a post to see real FCM HTTP v1 delivery logs here.</p>
                <?php else : ?>
                    <div class="netoday-table-scroll">
                        <table class="widefat striped">
                            <thead>
                                <tr>
                                    <th>Timestamp (UTC)</th>
                                    <th>Type</th>
                                    <th>Post</th>
                                    <th>Target / Category</th>
                                    <th>Title &amp; Body</th>
                                    <th>Status</th>
                                    <th>FCM Response / Error</th>
                                </tr>
                            </thead>
                            <tbody>
                                <?php foreach ( $logs as $row ) : ?>
                                    <tr>
                                        <td><code><?php echo esc_html( (string) $row->created_at ); ?></code></td>
                                        <td><span class="netoday-pill"><?php echo esc_html( (string) $row->event_type ); ?></span></td>
                                        <td>
                                            <?php if ( (int) $row->post_id > 0 ) : ?>
                                                <a href="<?php echo esc_url( (string) get_edit_post_link( (int) $row->post_id ) ); ?>">#<?php echo (int) $row->post_id; ?></a>
                                            <?php else : ?>
                                                —
                                            <?php endif; ?>
                                        </td>
                                        <td>
                                            <strong><?php echo esc_html( (string) $row->category ); ?></strong><br />
                                            <small><?php echo esc_html( (string) $row->target_type . ': ' . (string) $row->target_value ); ?></small>
                                        </td>
                                        <td>
                                            <strong><?php echo esc_html( (string) $row->title ); ?></strong><br />
                                            <span><?php echo esc_html( mb_substr( (string) $row->body, 0, 120 ) ); ?></span>
                                        </td>
                                        <td>
                                            <span class="netoday-badge <?php echo 'success' === $row->status ? 'netoday-badge-ok' : 'netoday-badge-err'; ?>">
                                                <?php echo 'success' === $row->status ? 'OK' : 'FAILED'; ?> (<?php echo (int) $row->http_code; ?>)
                                            </span>
                                        </td>
                                        <td class="netoday-resp-cell">
                                            <?php if ( 'success' === $row->status ) : ?>
                                                <code><?php echo esc_html( (string) $row->fcm_message_id ); ?></code>
                                            <?php else : ?>
                                                <span class="text-err"><?php echo esc_html( (string) $row->error_message ); ?></span>
                                            <?php endif; ?>
                                        </td>
                                    </tr>
                                <?php endforeach; ?>
                            </tbody>
                        </table>
                    </div>
                <?php endif; ?>
            </div>
        </div>
        <?php
    }
}
