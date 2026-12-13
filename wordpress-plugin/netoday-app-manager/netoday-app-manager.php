<?php
/**
 * Plugin Name:       NEToday App Manager
 * Plugin URI:        https://netoday.in/
 * Description:       Production Firebase Cloud Messaging (HTTP v1) push notification manager for the NEToday Android app (in.netoday.app). Supports automatic new-post & meaningful-update alerts, duplicate protection, 10 category topics + general topic, post-editor controls, live preview, test pushes, and real delivery logs.
 * Version:           2.3.0
 * Requires at least: 5.8
 * Requires PHP:      7.4
 * Author:            NEToday Editorial Engineering
 * Author URI:        https://netoday.in/
 * License:           GPL-2.0-or-later
 * Text Domain:       netoday-app-manager
 *
 * RECOMMENDED SECURE HOSTINGER CONFIGURATION (add to wp-config.php ABOVE "That's all, stop editing!"):
 *   define( 'NETODAY_FIREBASE_PROJECT_ID', 'gen-lang-client-0141872699' );
 *   define( 'NETODAY_FIREBASE_SA_PATH', '/home/YOUR_HOSTINGER_USER/secure_keys/firebase-service-account.json' );
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

define( 'NETODAY_AM_VERSION', '2.3.0' );
define( 'NETODAY_AM_PLUGIN_FILE', __FILE__ );
define( 'NETODAY_AM_PLUGIN_DIR', plugin_dir_path( __FILE__ ) );
define( 'NETODAY_AM_PLUGIN_URL', plugin_dir_url( __FILE__ ) );
define( 'NETODAY_AM_OPTION_KEY', 'netoday_app_manager_settings' );
define( 'NETODAY_AM_DEFAULT_TITLE', 'NEToday – Latest Job Update' );

require_once NETODAY_AM_PLUGIN_DIR . 'includes/class-netoday-categories.php';
require_once NETODAY_AM_PLUGIN_DIR . 'includes/class-netoday-logger.php';
require_once NETODAY_AM_PLUGIN_DIR . 'includes/class-netoday-device-registry.php';
require_once NETODAY_AM_PLUGIN_DIR . 'includes/class-netoday-fcm-client.php';
require_once NETODAY_AM_PLUGIN_DIR . 'includes/class-netoday-post-hooks.php';
require_once NETODAY_AM_PLUGIN_DIR . 'includes/class-netoday-admin.php';

final class Netoday_App_Manager {

    /**
     * Default plugin settings.
     *
     * @return array<string, mixed>
     */
    public static function default_settings(): array {
        return array(
            'firebase_project_id'     => defined( 'NETODAY_FIREBASE_PROJECT_ID' )
                ? self::normalize_config_string( (string) NETODAY_FIREBASE_PROJECT_ID )
                : 'gen-lang-client-0141872699',
            'service_account_path'    => '',
            'auto_enabled'            => 1,
            'new_post_enabled'        => 1,
            'post_update_enabled'     => 0,
            'default_title'           => NETODAY_AM_DEFAULT_TITLE,
            'body_source'             => 'post_title', // 'post_title' | 'excerpt'
            'audience_mode'           => 'general_and_category', // 'general_and_category' | 'general_only' | 'category_only'
            'default_category'        => 'all_india_govt_jobs',
            'enabled_categories'      => array_keys( Netoday_Categories::category_topics() ),
            'update_cooldown_minutes' => 15,
            'log_retention_days'      => 30,
        );
    }

    /**
     * Returns merged plugin settings.
     *
     * @return array<string, mixed>
     */
    public static function get_settings(): array {
        $saved = get_option( NETODAY_AM_OPTION_KEY, array() );
        if ( ! is_array( $saved ) ) {
            $saved = array();
        }
        return wp_parse_args( $saved, self::default_settings() );
    }

    /**
     * Strips UTF-8 BOM, zero-width characters, whitespace, and accidental wrapping quotes from config strings.
     */
    public static function normalize_config_string( string $raw ): string {
        $clean = preg_replace( '/^\xEF\xBB\xBF/u', '', $raw );
        $clean = preg_replace( '/[\x{200B}-\x{200D}\x{FEFF}]/u', '', (string) $clean );
        $clean = trim( (string) $clean );

        // Remove accidental matching surrounding quotes copied into wp-config or settings
        if ( strlen( $clean ) >= 2 ) {
            $first = $clean[0];
            $last  = $clean[ strlen( $clean ) - 1 ];
            if ( ( "'" === $first && "'" === $last ) || ( '"' === $first && '"' === $last ) ) {
                $clean = trim( substr( $clean, 1, -1 ) );
            }
        }

        return $clean;
    }

    /**
     * Normalizes an absolute filesystem path for Linux/Hostinger without calling realpath().
     */
    public static function normalize_filesystem_path( string $path ): string {
        $clean = self::normalize_config_string( $path );
        if ( '' === $clean ) {
            return '';
        }

        // Convert Windows backslashes to forward slashes and collapse repeated slashes
        $clean = str_replace( '\\', '/', $clean );
        $clean = (string) preg_replace( '#/+#', '/', $clean );

        if ( strlen( $clean ) > 1 ) {
            $clean = rtrim( $clean, '/' );
        }

        return $clean;
    }

    /**
     * Resolves active Firebase Project ID (wp-config constant takes precedence).
     */
    public static function get_project_id(): string {
        if ( defined( 'NETODAY_FIREBASE_PROJECT_ID' ) ) {
            $const_val = self::normalize_config_string( (string) NETODAY_FIREBASE_PROJECT_ID );
            if ( '' !== $const_val ) {
                return $const_val;
            }
        }
        $settings = self::get_settings();
        return self::normalize_config_string( (string) ( $settings['firebase_project_id'] ?? '' ) );
    }

    /**
     * Reports where the active Firebase Project ID was loaded from.
     */
    public static function get_project_id_source(): string {
        if ( defined( 'NETODAY_FIREBASE_PROJECT_ID' ) && '' !== self::normalize_config_string( (string) NETODAY_FIREBASE_PROJECT_ID ) ) {
            return 'wp-config.php';
        }
        $settings = self::get_settings();
        if ( '' !== self::normalize_config_string( (string) ( $settings['firebase_project_id'] ?? '' ) ) ) {
            return 'plugin_settings';
        }
        return 'missing';
    }

    /**
     * Resolves active Firebase Service Account JSON path (wp-config constant takes precedence).
     */
    public static function get_service_account_path(): string {
        if ( defined( 'NETODAY_FIREBASE_SA_PATH' ) ) {
            $const_val = self::normalize_filesystem_path( (string) NETODAY_FIREBASE_SA_PATH );
            if ( '' !== $const_val ) {
                return $const_val;
            }
        }
        $settings = self::get_settings();
        return self::normalize_filesystem_path( (string) ( $settings['service_account_path'] ?? '' ) );
    }

    /**
     * Reports where the active Firebase Service Account path was loaded from.
     */
    public static function get_service_account_source(): string {
        if ( defined( 'NETODAY_FIREBASE_SA_PATH' ) && '' !== self::normalize_filesystem_path( (string) NETODAY_FIREBASE_SA_PATH ) ) {
            return 'wp-config.php';
        }
        $settings = self::get_settings();
        if ( '' !== self::normalize_filesystem_path( (string) ( $settings['service_account_path'] ?? '' ) ) ) {
            return 'plugin_settings';
        }
        return 'missing';
    }

    /**
     * Plugin activation: create custom database tables & initialize defaults.
     */
    public static function activate(): void {
        Netoday_Logger::create_tables();
        Netoday_Device_Registry::create_table();
        if ( false === get_option( NETODAY_AM_OPTION_KEY ) ) {
            add_option( NETODAY_AM_OPTION_KEY, self::default_settings(), '', false );
        }
        if ( ! wp_next_scheduled( 'netoday_am_daily_cleanup' ) ) {
            wp_schedule_event( time() + HOUR_IN_SECONDS, 'daily', 'netoday_am_daily_cleanup' );
        }
    }

    /**
     * Plugin deactivation: clear scheduled cleanup cron.
     */
    public static function deactivate(): void {
        wp_clear_scheduled_hook( 'netoday_am_daily_cleanup' );
    }

    /**
     * Bootstrap plugin runtime hooks.
     */
    public static function init(): void {
        Netoday_Logger::maybe_upgrade_tables();
        Netoday_Device_Registry::init();
        Netoday_Post_Hooks::init();
        Netoday_Admin::init();

        add_action( 'netoday_am_daily_cleanup', array( 'Netoday_Logger', 'prune_old_records' ) );
    }
}

register_activation_hook( __FILE__, array( 'Netoday_App_Manager', 'activate' ) );
register_deactivation_hook( __FILE__, array( 'Netoday_App_Manager', 'deactivate' ) );
add_action( 'plugins_loaded', array( 'Netoday_App_Manager', 'init' ) );
