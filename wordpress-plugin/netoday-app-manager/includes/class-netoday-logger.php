<?php
/**
 * Persistent MySQL delivery logger and atomic duplicate-event guard for NEToday App Manager.
 * Uses strictly parameterized $wpdb->prepare() queries for every database operation.
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_Logger {

    private const DB_VERSION_OPTION = 'netoday_am_db_version';
    private const DB_VERSION        = '2.0.0';

    public static function logs_table(): string {
        global $wpdb;
        return $wpdb->prefix . 'netoday_push_logs';
    }

    public static function dedup_table(): string {
        global $wpdb;
        return $wpdb->prefix . 'netoday_push_dedup';
    }

    public static function maybe_upgrade_tables(): void {
        if ( get_option( self::DB_VERSION_OPTION ) !== self::DB_VERSION ) {
            self::create_tables();
        }
    }

    public static function create_tables(): void {
        global $wpdb;
        require_once ABSPATH . 'wp-admin/includes/upgrade.php';

        $charset_collate = $wpdb->get_charset_collate();
        $logs_table      = self::logs_table();
        $dedup_table     = self::dedup_table();

        $sql_logs = "CREATE TABLE {$logs_table} (
            id BIGINT(20) UNSIGNED NOT NULL AUTO_INCREMENT,
            created_at DATETIME NOT NULL,
            post_id BIGINT(20) UNSIGNED NOT NULL DEFAULT 0,
            event_type VARCHAR(32) NOT NULL,
            event_id VARCHAR(128) NOT NULL,
            target_type VARCHAR(32) NOT NULL,
            target_value VARCHAR(255) NOT NULL,
            category VARCHAR(64) NOT NULL DEFAULT '',
            title VARCHAR(200) NOT NULL,
            body TEXT NOT NULL,
            article_url VARCHAR(500) NOT NULL DEFAULT '',
            status VARCHAR(16) NOT NULL,
            http_code SMALLINT(5) UNSIGNED NOT NULL DEFAULT 0,
            fcm_message_id VARCHAR(255) NOT NULL DEFAULT '',
            error_message TEXT NULL,
            triggered_by BIGINT(20) UNSIGNED NOT NULL DEFAULT 0,
            PRIMARY KEY (id),
            KEY idx_created_at (created_at),
            KEY idx_status (status),
            KEY idx_post_id (post_id),
            KEY idx_event_id (event_id)
        ) {$charset_collate};";

        $sql_dedup = "CREATE TABLE {$dedup_table} (
            id BIGINT(20) UNSIGNED NOT NULL AUTO_INCREMENT,
            event_id VARCHAR(128) NOT NULL,
            post_id BIGINT(20) UNSIGNED NOT NULL DEFAULT 0,
            event_type VARCHAR(32) NOT NULL,
            content_hash VARCHAR(64) NOT NULL DEFAULT '',
            created_at DATETIME NOT NULL,
            PRIMARY KEY (id),
            UNIQUE KEY uniq_event_id (event_id),
            KEY idx_post_event (post_id, event_type, created_at)
        ) {$charset_collate};";

        dbDelta( $sql_logs );
        dbDelta( $sql_dedup );
        update_option( self::DB_VERSION_OPTION, self::DB_VERSION, false );
    }

    /**
     * Atomically claims an event key in MySQL so concurrent requests or Gutenberg double-saves
     * can never dispatch duplicate push notifications.
     *
     * Returns true if claimed (safe to send), false if duplicate.
     */
    public static function claim_event( int $post_id, string $event_type, string $event_id, string $content_hash = '', int $cooldown_seconds = 0 ): bool {
        global $wpdb;
        $table = self::dedup_table();

        // Check recent duplicate within cooldown window for same post_id + event_type + content_hash
        if ( $post_id > 0 && '' !== $content_hash && $cooldown_seconds > 0 ) {
            $cutoff = gmdate( 'Y-m-d H:i:s', time() - $cooldown_seconds );
            $recent = (int) $wpdb->get_var(
                $wpdb->prepare(
                    "SELECT COUNT(*) FROM {$table} WHERE post_id = %d AND event_type = %s AND content_hash = %s AND created_at >= %s",
                    $post_id,
                    $event_type,
                    $content_hash,
                    $cutoff
                )
            );
            if ( $recent > 0 ) {
                return false;
            }
        }

        // Atomic INSERT IGNORE against UNIQUE(event_id)
        $inserted = $wpdb->query(
            $wpdb->prepare(
                "INSERT IGNORE INTO {$table} (event_id, post_id, event_type, content_hash, created_at) VALUES (%s, %d, %s, %s, %s)",
                substr( $event_id, 0, 128 ),
                $post_id,
                substr( $event_type, 0, 32 ),
                substr( $content_hash, 0, 64 ),
                current_time( 'mysql', true )
            )
        );

        return ( 1 === (int) $inserted );
    }

    /**
     * Releases a claimed event_id if FCM failed transiently and should remain retryable.
     */
    public static function release_event( string $event_id ): void {
        global $wpdb;
        $table = self::dedup_table();
        $wpdb->query(
            $wpdb->prepare(
                "DELETE FROM {$table} WHERE event_id = %s",
                substr( $event_id, 0, 128 )
            )
        );
    }

    /**
     * Records an actual FCM delivery attempt (real success or real failure response).
     *
     * @param array<string, mixed> $entry
     */
    public static function log_delivery( array $entry ): int {
        global $wpdb;
        $table = self::logs_table();

        $wpdb->insert(
            $table,
            array(
                'created_at'     => current_time( 'mysql', true ),
                'post_id'        => absint( $entry['post_id'] ?? 0 ),
                'event_type'     => sanitize_key( (string) ( $entry['event_type'] ?? 'manual' ) ),
                'event_id'       => substr( sanitize_text_field( (string) ( $entry['event_id'] ?? '' ) ), 0, 128 ),
                'target_type'    => sanitize_key( (string) ( $entry['target_type'] ?? 'topic' ) ),
                'target_value'   => substr( sanitize_text_field( (string) ( $entry['target_value'] ?? '' ) ), 0, 255 ),
                'category'       => substr( sanitize_key( (string) ( $entry['category'] ?? '' ) ), 0, 64 ),
                'title'          => mb_substr( sanitize_text_field( (string) ( $entry['title'] ?? '' ) ), 0, 200 ),
                'body'           => mb_substr( sanitize_textarea_field( (string) ( $entry['body'] ?? '' ) ), 0, 1000 ),
                'article_url'    => esc_url_raw( (string) ( $entry['article_url'] ?? '' ) ),
                'status'         => ( 'success' === ( $entry['status'] ?? '' ) ) ? 'success' : 'failed',
                'http_code'      => absint( $entry['http_code'] ?? 0 ),
                'fcm_message_id' => substr( sanitize_text_field( (string) ( $entry['fcm_message_id'] ?? '' ) ), 0, 255 ),
                'error_message'  => isset( $entry['error_message'] ) ? mb_substr( sanitize_textarea_field( (string) $entry['error_message'] ), 0, 2000 ) : null,
                'triggered_by'   => absint( $entry['triggered_by'] ?? get_current_user_id() ),
            ),
            array( '%s', '%d', '%s', '%s', '%s', '%s', '%s', '%s', '%s', '%s', '%s', '%d', '%s', '%s', '%d' )
        );

        return (int) $wpdb->insert_id;
    }

    /**
     * Fetches paginated delivery logs with optional status filter.
     *
     * @return array<int, object>
     */
    public static function get_logs( int $limit = 30, int $offset = 0, string $status_filter = 'all' ): array {
        global $wpdb;
        $table  = self::logs_table();
        $limit  = max( 1, min( 200, $limit ) );
        $offset = max( 0, $offset );

        if ( in_array( $status_filter, array( 'success', 'failed' ), true ) ) {
            return (array) $wpdb->get_results(
                $wpdb->prepare(
                    "SELECT * FROM {$table} WHERE status = %s ORDER BY id DESC LIMIT %d OFFSET %d",
                    $status_filter,
                    $limit,
                    $offset
                )
            );
        }

        return (array) $wpdb->get_results(
            $wpdb->prepare(
                "SELECT * FROM {$table} ORDER BY id DESC LIMIT %d OFFSET %d",
                $limit,
                $offset
            )
        );
    }

    /**
     * Returns summary statistics for the dashboard header cards.
     *
     * @return array<string, mixed>
     */
    public static function get_summary_stats(): array {
        global $wpdb;
        $table = self::logs_table();

        $total   = (int) $wpdb->get_var( "SELECT COUNT(*) FROM {$table}" );
        $success = (int) $wpdb->get_var( $wpdb->prepare( "SELECT COUNT(*) FROM {$table} WHERE status = %s", 'success' ) );
        $failed  = (int) $wpdb->get_var( $wpdb->prepare( "SELECT COUNT(*) FROM {$table} WHERE status = %s", 'failed' ) );
        $last_ok = $wpdb->get_row( $wpdb->prepare( "SELECT created_at, title, fcm_message_id FROM {$table} WHERE status = %s ORDER BY id DESC LIMIT 1", 'success' ) );
        $last_er = $wpdb->get_row( $wpdb->prepare( "SELECT created_at, error_message, http_code FROM {$table} WHERE status = %s ORDER BY id DESC LIMIT 1", 'failed' ) );

        return array(
            'total'          => $total,
            'success'        => $success,
            'failed'         => $failed,
            'last_success'   => $last_ok,
            'last_error'     => $last_er,
        );
    }

    public static function clear_logs(): void {
        global $wpdb;
        $table = self::logs_table();
        $wpdb->query( "TRUNCATE TABLE {$table}" );
    }

    public static function prune_old_records(): void {
        global $wpdb;
        $settings = Netoday_App_Manager::get_settings();
        $days     = max( 1, min( 365, absint( $settings['log_retention_days'] ?? 30 ) ) );
        $cutoff   = gmdate( 'Y-m-d H:i:s', time() - ( $days * DAY_IN_SECONDS ) );

        $logs_table  = self::logs_table();
        $dedup_table = self::dedup_table();

        $wpdb->query( $wpdb->prepare( "DELETE FROM {$logs_table} WHERE created_at < %s", $cutoff ) );
        $wpdb->query( $wpdb->prepare( "DELETE FROM {$dedup_table} WHERE created_at < %s", $cutoff ) );
    }
}
