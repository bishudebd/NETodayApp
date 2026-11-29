<?php
/**
 * Production WordPress REST API & MySQL Device Registry for NEToday Android FCM tokens.
 *
 * Endpoints:
 * - POST /wp-json/netoday/v1/devices/register
 *     Public app endpoint (no WordPress user login required). Validates app identity header,
 *     enforces IP rate limiting and strict FCM token validation, prevents duplicate registrations,
 *     stores device_id + fcm_token + platform + app_version + registered_at, and updates the
 *     existing row in place whenever Firebase rotates the token.
 * - GET /wp-json/netoday/v1/devices
 *     Administrator-only endpoint (manage_options) returning active counts & recent devices.
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_Device_Registry {

    private const DB_VERSION_OPTION = 'netoday_am_devices_db_version';
    private const DB_VERSION        = '2.2.0';
    private const REST_NAMESPACE    = 'netoday/v1';
    private const ALLOWED_APP_ID    = 'in.netoday.app';
    private const RATE_LIMIT_MAX    = 30;
    private const RATE_LIMIT_WINDOW = 600; // 10 minutes

    public static function init(): void {
        self::maybe_upgrade_table();
        add_action( 'rest_api_init', array( __CLASS__, 'register_rest_routes' ) );
    }

    public static function table_name(): string {
        global $wpdb;
        return $wpdb->prefix . 'netoday_fcm_devices';
    }

    public static function maybe_upgrade_table(): void {
        if ( get_option( self::DB_VERSION_OPTION ) !== self::DB_VERSION ) {
            self::create_table();
        }
    }

    public static function create_table(): void {
        global $wpdb;
        require_once ABSPATH . 'wp-admin/includes/upgrade.php';

        $table           = self::table_name();
        $charset_collate = $wpdb->get_charset_collate();

        $sql = "CREATE TABLE {$table} (
            id BIGINT(20) UNSIGNED NOT NULL AUTO_INCREMENT,
            device_id VARCHAR(64) NOT NULL,
            fcm_token VARCHAR(300) NOT NULL,
            platform VARCHAR(24) NOT NULL DEFAULT 'android',
            app_version VARCHAR(32) NOT NULL DEFAULT '',
            notifications_enabled TINYINT(1) UNSIGNED NOT NULL DEFAULT 1,
            topics_json TEXT NULL,
            registered_at DATETIME NOT NULL,
            updated_at DATETIME NOT NULL,
            last_seen_at DATETIME NOT NULL,
            is_active TINYINT(1) UNSIGNED NOT NULL DEFAULT 1,
            PRIMARY KEY (id),
            UNIQUE KEY uniq_device_id (device_id),
            UNIQUE KEY uniq_fcm_token (fcm_token),
            KEY idx_platform_active (platform, is_active),
            KEY idx_updated_at (updated_at)
        ) {$charset_collate};";

        dbDelta( $sql );
        update_option( self::DB_VERSION_OPTION, self::DB_VERSION, false );
    }

    public static function register_rest_routes(): void {
        register_rest_route(
            self::REST_NAMESPACE,
            '/devices/register',
            array(
                'methods'             => WP_REST_Server::CREATABLE,
                'callback'            => array( __CLASS__, 'handle_register_device' ),
                'permission_callback' => array( __CLASS__, 'check_public_registration_access' ),
            )
        );

        register_rest_route(
            self::REST_NAMESPACE,
            '/devices',
            array(
                'methods'             => WP_REST_Server::READABLE,
                'callback'            => array( __CLASS__, 'handle_list_devices' ),
                'permission_callback' => static function (): bool {
                    return current_user_can( 'manage_options' );
                },
            )
        );
    }

    /**
     * Secures the public device registration endpoint without requiring user login:
     * - Enforces HTTPS on live production sites.
     * - Requires the official NEToday Android app package header (X-NEToday-App-Id: in.netoday.app).
     * - Applies per-IP rate limiting to prevent abuse / DB flooding.
     *
     * @return true|WP_Error
     */
    public static function check_public_registration_access( WP_REST_Request $request ) {
        if ( ! is_ssl() && ! ( defined( 'WP_DEBUG' ) && WP_DEBUG ) ) {
            return new WP_Error(
                'netoday_https_required',
                'HTTPS is required for device registration.',
                array( 'status' => 403 )
            );
        }

        $app_id = trim( (string) $request->get_header( 'x-netoday-app-id' ) );
        if ( self::ALLOWED_APP_ID !== $app_id ) {
            return new WP_Error(
                'netoday_invalid_app_client',
                'Missing or invalid NEToday application identifier header.',
                array( 'status' => 403 )
            );
        }

        if ( self::is_ip_rate_limited() ) {
            return new WP_Error(
                'netoday_rate_limited',
                'Too many device registration requests. Please retry shortly.',
                array( 'status' => 429 )
            );
        }

        return true;
    }

    /**
     * Registers a new Android device or updates an existing device when Firebase refreshes its FCM token.
     * Guarantees zero duplicate registrations via UNIQUE(device_id) + UNIQUE(fcm_token) + previous_token matching.
     *
     * @return WP_REST_Response|WP_Error
     */
    public static function handle_register_device( WP_REST_Request $request ) {
        global $wpdb;
        $params = $request->get_json_params();
        if ( ! is_array( $params ) ) {
            $params = $request->get_params();
        }

        $device_id      = trim( (string) ( $params['device_id'] ?? '' ) );
        $fcm_token      = trim( (string) ( $params['fcm_token'] ?? '' ) );
        $previous_token = trim( (string) ( $params['previous_token'] ?? '' ) );
        $platform       = strtolower( trim( (string) ( $params['platform'] ?? 'android' ) ) );
        $app_version    = trim( (string) ( $params['app_version'] ?? '' ) );
        $notif_enabled  = isset( $params['notifications_enabled'] ) ? (bool) $params['notifications_enabled'] : true;
        $raw_topics     = isset( $params['topics'] ) && is_array( $params['topics'] ) ? $params['topics'] : array();
        $raw_reg_at     = $params['registered_at'] ?? null;

        if ( 1 !== preg_match( '/^[A-Za-z0-9_\-]{12,64}$/', $device_id ) ) {
            return new WP_Error(
                'netoday_invalid_device_id',
                'A valid device_id (12-64 alphanumeric/underscore/hyphen characters) is required.',
                array( 'status' => 400 )
            );
        }

        if ( ! self::is_valid_fcm_token( $fcm_token ) ) {
            return new WP_Error(
                'netoday_invalid_fcm_token',
                'A valid real Firebase Cloud Messaging registration token is required.',
                array( 'status' => 400 )
            );
        }

        if ( '' !== $previous_token && ! self::is_valid_fcm_token( $previous_token ) ) {
            $previous_token = '';
        }

        if ( ! in_array( $platform, array( 'android', 'ios' ), true ) ) {
            return new WP_Error(
                'netoday_invalid_platform',
                'Unsupported device platform.',
                array( 'status' => 400 )
            );
        }

        if ( '' === $app_version || 1 !== preg_match( '/^[0-9A-Za-z._\-+]{1,32}$/', $app_version ) ) {
            return new WP_Error(
                'netoday_invalid_app_version',
                'A valid app_version string is required.',
                array( 'status' => 400 )
            );
        }

        $clean_topics = array();
        foreach ( array_slice( $raw_topics, 0, 20 ) as $topic_raw ) {
            $normalized = Netoday_Categories::normalize_topic( (string) $topic_raw );
            if ( '' !== $normalized && Netoday_Categories::is_valid_topic( $normalized ) ) {
                $clean_topics[] = $normalized;
            }
        }
        $clean_topics = array_values( array_unique( $clean_topics ) );
        $topics_json  = wp_json_encode( $clean_topics );

        $now_utc       = current_time( 'mysql', true );
        $registered_at = self::parse_registration_timestamp( $raw_reg_at, $now_utc );
        $table         = self::table_name();

        // Find existing record by device_id, current fcm_token, or rotated previous_token
        $existing_by_device = $wpdb->get_row(
            $wpdb->prepare( "SELECT id, registered_at FROM {$table} WHERE device_id = %s LIMIT 1", $device_id )
        );
        $existing_by_token  = $wpdb->get_row(
            $wpdb->prepare( "SELECT id, device_id, registered_at FROM {$table} WHERE fcm_token = %s LIMIT 1", $fcm_token )
        );
        $existing_by_prev   = '' !== $previous_token
            ? $wpdb->get_row(
                $wpdb->prepare( "SELECT id, device_id, registered_at FROM {$table} WHERE fcm_token = %s LIMIT 1", $previous_token )
            )
            : null;

        $target_row = null;
        if ( $existing_by_device ) {
            $target_row = $existing_by_device;
            // Remove any duplicate row that held the same fcm_token under an older install ID
            if ( $existing_by_token && (int) $existing_by_token->id !== (int) $existing_by_device->id ) {
                $wpdb->query(
                    $wpdb->prepare( "DELETE FROM {$table} WHERE id = %d", (int) $existing_by_token->id )
                );
            }
            if ( $existing_by_prev && (int) $existing_by_prev->id !== (int) $existing_by_device->id ) {
                $wpdb->query(
                    $wpdb->prepare( "DELETE FROM {$table} WHERE id = %d", (int) $existing_by_prev->id )
                );
            }
        } elseif ( $existing_by_prev ) {
            $target_row = $existing_by_prev;
            if ( $existing_by_token && (int) $existing_by_token->id !== (int) $existing_by_prev->id ) {
                $wpdb->query(
                    $wpdb->prepare( "DELETE FROM {$table} WHERE id = %d", (int) $existing_by_token->id )
                );
            }
        } elseif ( $existing_by_token ) {
            $target_row = $existing_by_token;
        }

        if ( $target_row ) {
            $updated = $wpdb->update(
                $table,
                array(
                    'device_id'             => $device_id,
                    'fcm_token'             => $fcm_token,
                    'platform'              => $platform,
                    'app_version'           => $app_version,
                    'notifications_enabled' => $notif_enabled ? 1 : 0,
                    'topics_json'           => $topics_json,
                    'updated_at'            => $now_utc,
                    'last_seen_at'          => $now_utc,
                    'is_active'             => 1,
                ),
                array( 'id' => (int) $target_row->id ),
                array( '%s', '%s', '%s', '%s', '%d', '%s', '%s', '%s', '%d' ),
                array( '%d' )
            );

            if ( false === $updated ) {
                return new WP_Error(
                    'netoday_db_update_failed',
                    'Unable to update device registration.',
                    array( 'status' => 500 )
                );
            }

            return new WP_REST_Response(
                array(
                    'success'       => true,
                    'action'        => 'updated',
                    'device_id'     => $device_id,
                    'registered_at' => (string) $target_row->registered_at,
                    'updated_at'    => $now_utc,
                    'general_topic' => Netoday_Categories::GENERAL_TOPIC,
                ),
                200
            );
        }

        $inserted = $wpdb->insert(
            $table,
            array(
                'device_id'             => $device_id,
                'fcm_token'             => $fcm_token,
                'platform'              => $platform,
                'app_version'           => $app_version,
                'notifications_enabled' => $notif_enabled ? 1 : 0,
                'topics_json'           => $topics_json,
                'registered_at'         => $registered_at,
                'updated_at'            => $now_utc,
                'last_seen_at'          => $now_utc,
                'is_active'             => 1,
            ),
            array( '%s', '%s', '%s', '%s', '%d', '%s', '%s', '%s', '%s', '%d' )
        );

        if ( false === $inserted ) {
            // Concurrent race fallback: update existing row by device_id if another request inserted first
            $wpdb->update(
                $table,
                array(
                    'fcm_token'             => $fcm_token,
                    'platform'              => $platform,
                    'app_version'           => $app_version,
                    'notifications_enabled' => $notif_enabled ? 1 : 0,
                    'topics_json'           => $topics_json,
                    'updated_at'            => $now_utc,
                    'last_seen_at'          => $now_utc,
                    'is_active'             => 1,
                ),
                array( 'device_id' => $device_id ),
                array( '%s', '%s', '%s', '%d', '%s', '%s', '%s', '%d' ),
                array( '%s' )
            );
            return new WP_REST_Response(
                array(
                    'success'       => true,
                    'action'        => 'updated',
                    'device_id'     => $device_id,
                    'registered_at' => $registered_at,
                    'updated_at'    => $now_utc,
                    'general_topic' => Netoday_Categories::GENERAL_TOPIC,
                ),
                200
            );
        }

        return new WP_REST_Response(
            array(
                'success'       => true,
                'action'        => 'created',
                'device_id'     => $device_id,
                'registered_at' => $registered_at,
                'updated_at'    => $now_utc,
                'general_topic' => Netoday_Categories::GENERAL_TOPIC,
            ),
            200
        );
    }

    /**
     * Admin-only REST endpoint returning device registration stats and recent devices.
     */
    public static function handle_list_devices( WP_REST_Request $request ): WP_REST_Response {
        $limit   = max( 1, min( 100, absint( $request->get_param( 'limit' ) ?? 30 ) ) );
        $devices = self::get_recent_devices( $limit );
        $items   = array();

        foreach ( $devices as $row ) {
            $token   = (string) $row->fcm_token;
            $items[] = array(
                'id'                    => (int) $row->id,
                'device_id'             => (string) $row->device_id,
                'token_preview'         => substr( $token, 0, 16 ) . '…' . substr( $token, -8 ),
                'platform'              => (string) $row->platform,
                'app_version'           => (string) $row->app_version,
                'notifications_enabled' => (bool) $row->notifications_enabled,
                'is_active'             => (bool) $row->is_active,
                'registered_at'         => (string) $row->registered_at,
                'updated_at'            => (string) $row->updated_at,
            );
        }

        return new WP_REST_Response(
            array(
                'active_count' => self::get_active_count(),
                'total_count'  => self::get_total_count(),
                'devices'      => $items,
            ),
            200
        );
    }

    /**
     * Marks a token inactive if FCM HTTP v1 reports UNREGISTERED / NOT_FOUND.
     */
    public static function deactivate_token( string $fcm_token ): void {
        global $wpdb;
        $clean = trim( $fcm_token );
        if ( '' === $clean ) {
            return;
        }
        $table = self::table_name();
        $wpdb->update(
            $table,
            array(
                'is_active'  => 0,
                'updated_at' => current_time( 'mysql', true ),
            ),
            array( 'fcm_token' => $clean ),
            array( '%d', '%s' ),
            array( '%s' )
        );
    }

    public static function get_active_count(): int {
        global $wpdb;
        $table = self::table_name();
        return (int) $wpdb->get_var( $wpdb->prepare( "SELECT COUNT(*) FROM {$table} WHERE is_active = %d", 1 ) );
    }

    public static function get_total_count(): int {
        global $wpdb;
        $table = self::table_name();
        return (int) $wpdb->get_var( "SELECT COUNT(*) FROM {$table}" );
    }

    /**
     * @return array<int, object>
     */
    public static function get_recent_devices( int $limit = 25 ): array {
        global $wpdb;
        $table = self::table_name();
        $limit = max( 1, min( 100, $limit ) );
        return (array) $wpdb->get_results(
            $wpdb->prepare(
                "SELECT * FROM {$table} ORDER BY is_active DESC, updated_at DESC LIMIT %d",
                $limit
            )
        );
    }

    /**
     * Validates that a token has the realistic structure of a real Firebase Cloud Messaging token
     * and rejects obvious placeholder/demo/fake tokens.
     */
    private static function is_valid_fcm_token( string $token ): bool {
        $len = strlen( $token );
        if ( $len < 80 || $len > 300 ) {
            return false;
        }
        if ( 1 !== preg_match( '/^[A-Za-z0-9\-_:]+$/', $token ) ) {
            return false;
        }
        $lower = strtolower( $token );
        foreach ( array( 'fake', 'sample', 'demo', 'dummy', 'placeholder', 'test_token' ) as $blocked ) {
            if ( false !== strpos( $lower, $blocked ) ) {
                return false;
            }
        }
        return true;
    }

    /**
     * Converts epoch milliseconds or seconds (or ISO string) into MySQL UTC DATETIME.
     *
     * @param mixed $raw
     */
    private static function parse_registration_timestamp( $raw, string $fallback_utc ): string {
        if ( is_numeric( $raw ) ) {
            $num = (float) $raw;
            if ( $num > 100000000000 ) {
                $ts = (int) floor( $num / 1000 );
            } else {
                $ts = (int) floor( $num );
            }
            $now = time();
            // Accept reasonable timestamps (within +/- 1 day of current UTC time to prevent clock spoofing)
            if ( $ts > 1700000000 && abs( $now - $ts ) <= DAY_IN_SECONDS ) {
                return gmdate( 'Y-m-d H:i:s', $ts );
            }
        }
        return $fallback_utc;
    }

    private static function is_ip_rate_limited(): bool {
        $ip  = isset( $_SERVER['REMOTE_ADDR'] ) ? (string) $_SERVER['REMOTE_ADDR'] : 'unknown';
        $key = 'netoday_reg_rl_' . substr( hash( 'sha256', $ip ), 0, 16 );
        $cnt = (int) get_transient( $key );
        if ( $cnt >= self::RATE_LIMIT_MAX ) {
            return true;
        }
        set_transient( $key, $cnt + 1, self::RATE_LIMIT_WINDOW );
        return false;
    }
}
