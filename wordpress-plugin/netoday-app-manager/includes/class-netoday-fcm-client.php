<?php
/**
 * Secure Firebase Cloud Messaging (FCM) HTTP v1 API client.
 *
 * Hostinger-compatible production implementation:
 * - Resolves NETODAY_FIREBASE_PROJECT_ID and NETODAY_FIREBASE_SA_PATH safely without failing on
 *   CloudLinux/Hostinger execute-only parent directories where realpath() returns false.
 * - Explicitly detects PHP open_basedir restrictions, missing files, directory paths, OS permission
 *   mismatches, UTF-8 BOMs, invalid JSON, malformed private keys, and project_id mismatches.
 * - Authenticates strictly via Google OAuth 2.0 RS256 Service Account JWT.
 * - Verifies all 5 connection stages including live FCM HTTP v1 dry-run (validate_only: true)
 *   without sending any actual notification to users.
 * - Never exposes private_key, client_email, access_token, or raw JSON contents in UI or logs.
 * - Automatically retries once on HTTP 401 token expiration.
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_FCM_Client {

    private const TOKEN_TRANSIENT_PREFIX = 'netoday_am_fcm_oauth_v3_';
    private const LEGACY_TRANSIENT_KEY   = 'netoday_am_fcm_oauth_token_v2';
    private const DEFAULT_OAUTH_URL      = 'https://oauth2.googleapis.com/token';
    private const FCM_SCOPE              = 'https://www.googleapis.com/auth/firebase.messaging';

    /**
     * Allowed Google OAuth 2.0 token endpoints (prevents SSRF if JSON were altered).
     *
     * @var array<int, string>
     */
    private const ALLOWED_TOKEN_HOSTS = array(
        'oauth2.googleapis.com',
        'accounts.google.com',
    );

    /**
     * Clears cached OAuth 2.0 Bearer tokens (called when settings change or during diagnostics).
     */
    public static function clear_token_cache(): void {
        delete_transient( self::LEGACY_TRANSIENT_KEY );
        $project_id = Netoday_App_Manager::get_project_id();
        if ( '' !== $project_id ) {
            delete_transient( self::token_transient_key( $project_id ) );
        }
    }

    /**
     * Evaluates local Stages 1-3 without making any external network calls (fast for dashboard load).
     *
     * @return array<string, mixed>
     */
    public static function inspect_configuration(): array {
        $eval = self::evaluate_local_stages();

        $local_ok = $eval['local_ok'];
        $stages   = $eval['stages'];

        $stages['oauth_authenticated'] = array(
            'label'   => 'OAuth 2.0 Authentication',
            'status'  => $local_ok ? 'pending' : 'blocked',
            'message' => $local_ok
                ? 'Ready to verify live Google OAuth 2.0 RS256 token exchange. Click "Run 5-Stage Firebase Diagnostics" to test.'
                : 'Blocked until Stages 1–3 pass.',
        );
        $stages['fcm_api_connected'] = array(
            'label'   => 'FCM HTTP v1 API Connection',
            'status'  => $local_ok ? 'pending' : 'blocked',
            'message' => $local_ok
                ? 'Ready to verify FCM HTTP v1 API using dry-run (validate_only: true — sends zero notifications).'
                : 'Blocked until OAuth 2.0 authentication succeeds.',
        );

        return array(
            'ready'               => $local_ok,
            'project_id'          => $eval['project_id'],
            'project_source'      => $eval['project_source'],
            'sa_configured'       => $eval['sa_configured'],
            'sa_source'           => $eval['sa_source'],
            'openssl_ok'          => $eval['openssl_ok'],
            'open_basedir_active' => $eval['open_basedir_active'],
            'realpath_bypassed'   => $eval['realpath_bypassed'],
            'issues'              => $eval['issues'],
            'warnings'            => $eval['warnings'],
            'stages'              => $stages,
        );
    }

    /**
     * Executes all 5 live Firebase verification stages WITHOUT delivering any notification to users
     * (Stage 5 uses FCM HTTP v1 `validate_only: true`). Never returns a fake success.
     *
     * @return array<string, mixed>
     */
    public static function run_full_diagnostics(): array {
        self::clear_token_cache();
        $eval     = self::evaluate_local_stages();
        $stages   = $eval['stages'];
        $warnings = $eval['warnings'];

        if ( ! $eval['local_ok'] || ! is_array( $eval['credentials'] ) ) {
            $stages['oauth_authenticated'] = array(
                'label'   => 'OAuth 2.0 Authentication',
                'status'  => 'blocked',
                'message' => 'Skipped because local credential/project checks failed.',
            );
            $stages['fcm_api_connected'] = array(
                'label'   => 'FCM HTTP v1 API Connection',
                'status'  => 'blocked',
                'message' => 'Skipped because OAuth 2.0 authentication could not run.',
            );

            return array(
                'connected'  => false,
                'message'    => ! empty( $eval['issues'] ) ? implode( ' ', $eval['issues'] ) : 'Firebase local configuration checks failed.',
                'warnings'   => $warnings,
                'stages'     => $stages,
                'checked_at' => gmdate( 'Y-m-d H:i:s \U\T\C' ),
            );
        }

        $credentials = $eval['credentials'];
        $project_id  = $eval['project_id'];

        // Stage 4: Live Google OAuth 2.0 RS256 token exchange
        $token = self::request_oauth2_token_from_credentials( $credentials, $project_id, true );
        if ( is_wp_error( $token ) ) {
            $oauth_err = $token->get_error_message();
            $stages['oauth_authenticated'] = array(
                'label'   => 'OAuth 2.0 Authentication',
                'status'  => 'fail',
                'message' => $oauth_err,
            );
            $stages['fcm_api_connected'] = array(
                'label'   => 'FCM HTTP v1 API Connection',
                'status'  => 'blocked',
                'message' => 'Skipped because OAuth 2.0 authentication failed.',
            );

            return array(
                'connected'  => false,
                'message'    => 'Stage 4 (OAuth 2.0 Authentication) failed: ' . $oauth_err,
                'warnings'   => $warnings,
                'stages'     => $stages,
                'checked_at' => gmdate( 'Y-m-d H:i:s \U\T\C' ),
            );
        }

        $stages['oauth_authenticated'] = array(
            'label'   => 'OAuth 2.0 Authentication',
            'status'  => 'pass',
            'message' => 'RS256 service account JWT signed and exchanged with Google OAuth 2.0 for firebase.messaging scope.',
        );

        // Stage 5: Live FCM HTTP v1 API dry-run check (validate_only: true — delivers ZERO notifications)
        $endpoint = self::build_fcm_endpoint( $project_id );
        $dry_run_payload = array(
            'validate_only' => true,
            'message'       => array(
                'topic'        => Netoday_Categories::GENERAL_TOPIC,
                'notification' => array(
                    'title' => 'NEToday Diagnostic Check',
                    'body'  => 'Dry-run validation only (not delivered to devices)',
                ),
                'data'         => array(
                    'notification_type' => 'diagnostic_dry_run',
                    'category'          => Netoday_Categories::GENERAL_TOPIC,
                ),
            ),
        );

        $fcm_check = self::post_fcm_request( $endpoint, $token, $dry_run_payload );

        // Retry once if Google returned 401
        if ( ! is_wp_error( $fcm_check ) && 401 === (int) $fcm_check['http_code'] ) {
            self::clear_token_cache();
            $retry_token = self::request_oauth2_token_from_credentials( $credentials, $project_id, true );
            if ( ! is_wp_error( $retry_token ) ) {
                $fcm_check = self::post_fcm_request( $endpoint, $retry_token, $dry_run_payload );
            }
        }

        if ( is_wp_error( $fcm_check ) ) {
            $err = 'Outbound HTTPS request to FCM HTTP v1 failed: ' . $fcm_check->get_error_message();
            $stages['fcm_api_connected'] = array(
                'label'   => 'FCM HTTP v1 API Connection',
                'status'  => 'fail',
                'message' => $err,
            );
            return array(
                'connected'  => false,
                'message'    => 'Stage 5 (FCM HTTP v1 API Connection) failed: ' . $err,
                'warnings'   => $warnings,
                'stages'     => $stages,
                'checked_at' => gmdate( 'Y-m-d H:i:s \U\T\C' ),
            );
        }

        $http_code = (int) $fcm_check['http_code'];
        $decoded   = $fcm_check['decoded'];

        if ( $http_code >= 200 && $http_code < 300 && ! empty( $decoded['name'] ) ) {
            $stages['fcm_api_connected'] = array(
                'label'   => 'FCM HTTP v1 API Connection',
                'status'  => 'pass',
                'message' => sprintf(
                    'FCM HTTP v1 endpoint verified via dry-run (validate_only: true, HTTP %d) for project %s. Zero push notifications were sent.',
                    $http_code,
                    $project_id
                ),
            );

            return array(
                'connected'  => true,
                'message'    => sprintf(
                    'All 5 Firebase checks passed for project %s. FCM HTTP v1 API dry-run verified (no push sent).',
                    $project_id
                ),
                'warnings'   => $warnings,
                'stages'     => $stages,
                'checked_at' => gmdate( 'Y-m-d H:i:s \U\T\C' ),
            );
        }

        $api_err = self::format_fcm_http_error( $http_code, $decoded, (string) $fcm_check['raw_body'], $project_id );
        $stages['fcm_api_connected'] = array(
            'label'   => 'FCM HTTP v1 API Connection',
            'status'  => 'fail',
            'message' => $api_err,
        );

        return array(
            'connected'  => false,
            'message'    => 'Stage 5 (FCM HTTP v1 API Connection) failed: ' . $api_err,
            'warnings'   => $warnings,
            'stages'     => $stages,
            'checked_at' => gmdate( 'Y-m-d H:i:s \U\T\C' ),
        );
    }

    /**
     * Backwards-compatible wrapper for live Firebase diagnostics.
     *
     * @return array<string, mixed>
     */
    public static function test_connection(): array {
        return self::run_full_diagnostics();
    }

    /**
     * Dispatches a push notification via FCM HTTP v1 API and records the real result in MySQL logs.
     *
     * @param array<string, mixed> $args
     * @return array<string, mixed>
     */
    public static function send_notification( array $args ): array {
        $project_id        = Netoday_App_Manager::get_project_id();
        $post_id           = absint( $args['post_id'] ?? 0 );
        $article_url       = esc_url_raw( (string) ( $args['article_url'] ?? 'https://netoday.in/' ) );
        $notification_type = sanitize_key( (string) ( $args['notification_type'] ?? 'manual' ) );
        $category          = Netoday_Categories::normalize_topic( (string) ( $args['category'] ?? 'all_india_govt_jobs' ) );
        $title             = mb_substr( trim( sanitize_text_field( (string) ( $args['title'] ?? NETODAY_AM_DEFAULT_TITLE ) ) ), 0, 120 );
        $body              = mb_substr( trim( sanitize_textarea_field( (string) ( $args['body'] ?? '' ) ) ), 0, 240 );
        $image_url         = esc_url_raw( (string) ( $args['image_url'] ?? '' ) );
        $timestamp         = (string) ( $args['timestamp'] ?? time() );
        $event_id          = sanitize_text_field( (string) ( $args['event_id'] ?? self::generate_event_id( $post_id, $notification_type ) ) );
        $target_mode       = sanitize_key( (string) ( $args['target_mode'] ?? 'general_and_category' ) );
        $device_token      = trim( (string) ( $args['device_token'] ?? '' ) );

        if ( '' === $title ) {
            $title = NETODAY_AM_DEFAULT_TITLE;
        }
        if ( '' === $body ) {
            $body = 'Tap to read the latest update on NEToday.in';
        }
        if ( '' === $category || ! Netoday_Categories::is_valid_topic( $category ) ) {
            $category = Netoday_Categories::GENERAL_TOPIC;
        }

        // Build target routing (token vs topic vs combined condition)
        $message_target = array();
        $target_type    = 'topic';
        $target_value   = Netoday_Categories::GENERAL_TOPIC;
        $data_topic     = Netoday_Categories::GENERAL_TOPIC;

        if ( 'token' === $target_mode ) {
            if ( strlen( $device_token ) < 20 ) {
                return self::fail_and_log(
                    $post_id,
                    $notification_type,
                    $event_id,
                    'token',
                    '(invalid token)',
                    $category,
                    $title,
                    $body,
                    $article_url,
                    0,
                    'A valid Android FCM device registration token is required for direct token delivery.'
                );
            }
            $message_target = array( 'token' => $device_token );
            $target_type    = 'token';
            $target_value   = substr( $device_token, 0, 18 ) . '…' . substr( $device_token, -8 );
            $data_topic     = $category;
        } elseif ( 'category_only' === $target_mode && Netoday_Categories::GENERAL_TOPIC !== $category ) {
            $message_target = array( 'topic' => $category );
            $target_type    = 'topic';
            $target_value   = $category;
            $data_topic     = $category;
        } elseif ( 'general_only' === $target_mode || Netoday_Categories::GENERAL_TOPIC === $category ) {
            $message_target = array( 'topic' => Netoday_Categories::GENERAL_TOPIC );
            $target_type    = 'topic';
            $target_value   = Netoday_Categories::GENERAL_TOPIC;
            $data_topic     = Netoday_Categories::GENERAL_TOPIC;
        } else {
            // FCM condition delivers ONCE to devices subscribed to general OR category topic
            $condition      = sprintf( "'%s' in topics || '%s' in topics", Netoday_Categories::GENERAL_TOPIC, $category );
            $message_target = array( 'condition' => $condition );
            $target_type    = 'condition';
            $target_value   = $condition;
            $data_topic     = $category;
        }

        // Validate credentials & project ID via the Hostinger-safe loader
        $eval = self::evaluate_local_stages();
        if ( ! $eval['local_ok'] || ! is_array( $eval['credentials'] ) ) {
            $err = ! empty( $eval['issues'] )
                ? implode( ' ', $eval['issues'] )
                : 'Firebase credentials or project configuration is invalid.';
            return self::fail_and_log(
                $post_id,
                $notification_type,
                $event_id,
                $target_type,
                $target_value,
                $category,
                $title,
                $body,
                $article_url,
                0,
                $err
            );
        }

        $credentials  = $eval['credentials'];
        $project_id   = $eval['project_id'];
        $access_token = self::request_oauth2_token_from_credentials( $credentials, $project_id, false );
        if ( is_wp_error( $access_token ) ) {
            return self::fail_and_log(
                $post_id,
                $notification_type,
                $event_id,
                $target_type,
                $target_value,
                $category,
                $title,
                $body,
                $article_url,
                0,
                $access_token->get_error_message()
            );
        }

        $channel_id = Netoday_Categories::resolve_android_channel( $category );

        // All FCM HTTP v1 `data` values MUST be strings
        $data_payload = array(
            'post_id'           => (string) $post_id,
            'article_id'        => (string) $post_id,
            'article_url'       => $article_url,
            'notification_type' => $notification_type,
            'category'          => $category,
            'topic'             => $data_topic,
            'timestamp'         => $timestamp,
            'event_id'          => $event_id,
            'title'             => $title,
            'body'              => $body,
        );
        if ( '' !== $image_url ) {
            $data_payload['image_url'] = $image_url;
        }

        $android_notification = array(
            'channel_id' => $channel_id,
            'sound'      => 'default',
            'color'      => '#0B2D5C',
        );
        if ( '' !== $image_url ) {
            $android_notification['image'] = $image_url;
        }

        $android_config = array(
            'priority'     => 'HIGH',
            'ttl'          => '86400s',
            'notification' => $android_notification,
        );
        if ( $post_id > 0 ) {
            $android_config['collapse_key'] = 'netoday_post_' . $post_id;
        }

        $message = array_merge(
            $message_target,
            array(
                'notification' => array(
                    'title' => $title,
                    'body'  => $body,
                ),
                'data'         => $data_payload,
                'android'      => $android_config,
            )
        );

        $endpoint = self::build_fcm_endpoint( $project_id );
        $payload  = array( 'message' => $message );
        $result   = self::post_fcm_request( $endpoint, $access_token, $payload );

        // Automatic single retry on HTTP 401 (expired/revoked cached OAuth token)
        if ( ! is_wp_error( $result ) && 401 === (int) $result['http_code'] ) {
            self::clear_token_cache();
            $fresh_token = self::request_oauth2_token_from_credentials( $credentials, $project_id, true );
            if ( ! is_wp_error( $fresh_token ) ) {
                $result = self::post_fcm_request( $endpoint, $fresh_token, $payload );
            }
        }

        if ( is_wp_error( $result ) ) {
            return self::fail_and_log(
                $post_id,
                $notification_type,
                $event_id,
                $target_type,
                $target_value,
                $category,
                $title,
                $body,
                $article_url,
                0,
                'HTTP request to FCM failed: ' . $result->get_error_message()
            );
        }

        $http_code = (int) $result['http_code'];
        $raw_body  = (string) $result['raw_body'];
        $decoded   = $result['decoded'];

        if ( $http_code >= 200 && $http_code < 300 && ! empty( $decoded['name'] ) ) {
            $message_id = (string) $decoded['name'];
            Netoday_Logger::log_delivery(
                array(
                    'post_id'        => $post_id,
                    'event_type'     => $notification_type,
                    'event_id'       => $event_id,
                    'target_type'    => $target_type,
                    'target_value'   => $target_value,
                    'category'       => $category,
                    'title'          => $title,
                    'body'           => $body,
                    'article_url'    => $article_url,
                    'status'         => 'success',
                    'http_code'      => $http_code,
                    'fcm_message_id' => $message_id,
                )
            );
            return array(
                'success'        => true,
                'http_code'      => $http_code,
                'fcm_message_id' => $message_id,
                'error'          => '',
                'event_id'       => $event_id,
            );
        }

        // Automatically deactivate stale/uninstalled FCM tokens reported by Google FCM HTTP v1
        if ( 'token' === $target_mode && '' !== $device_token && self::is_unregistered_token_error( $http_code, $decoded ) ) {
            Netoday_Device_Registry::deactivate_token( $device_token );
        }

        $api_err = self::format_fcm_http_error( $http_code, $decoded, $raw_body, $project_id );
        return self::fail_and_log(
            $post_id,
            $notification_type,
            $event_id,
            $target_type,
            $target_value,
            $category,
            $title,
            $body,
            $article_url,
            $http_code,
            $api_err
        );
    }

    /**
     * Checks whether an FCM HTTP v1 error indicates a permanently unregistered/uninstalled device token.
     *
     * @param mixed $decoded
     */
    private static function is_unregistered_token_error( int $http_code, $decoded ): bool {
        if ( 404 === $http_code ) {
            return true;
        }
        if ( ! is_array( $decoded ) || empty( $decoded['error'] ) || ! is_array( $decoded['error'] ) ) {
            return false;
        }
        $status = strtoupper( (string) ( $decoded['error']['status'] ?? '' ) );
        if ( 'NOT_FOUND' === $status || 'UNREGISTERED' === $status ) {
            return true;
        }
        $details = $decoded['error']['details'] ?? array();
        if ( is_array( $details ) ) {
            foreach ( $details as $detail ) {
                if ( is_array( $detail ) && 'UNREGISTERED' === strtoupper( (string) ( $detail['errorCode'] ?? '' ) ) ) {
                    return true;
                }
            }
        }
        return false;
    }

    public static function generate_event_id( int $post_id, string $event_type, string $fingerprint = '' ): string {
        $suffix = '' !== $fingerprint
            ? substr( hash( 'sha256', $fingerprint ), 0, 16 )
            : bin2hex( random_bytes( 8 ) );
        return sprintf( 'wp_%d_%s_%s', $post_id, sanitize_key( $event_type ), $suffix );
    }

    /**
     * Evaluates local Stages 1, 2, and 3 using Hostinger-safe filesystem detection.
     *
     * @return array<string, mixed>
     */
    private static function evaluate_local_stages(): array {
        $project_id     = Netoday_App_Manager::get_project_id();
        $project_source = Netoday_App_Manager::get_project_id_source();
        $sa_path        = Netoday_App_Manager::get_service_account_path();
        $sa_source      = Netoday_App_Manager::get_service_account_source();
        $openssl_ok     = function_exists( 'openssl_sign' ) && function_exists( 'openssl_pkey_get_private' );
        $open_basedir   = self::inspect_open_basedir( $sa_path );

        $issues            = array();
        $warnings          = array();
        $realpath_bypassed = false;
        $credentials       = null;

        // Default stage states
        $stage1 = array(
            'label'   => 'Credentials Detected',
            'status'  => 'fail',
            'message' => '',
        );
        $stage2 = array(
            'label'   => 'JSON Validation',
            'status'  => 'blocked',
            'message' => 'Waiting for Stage 1 (Credentials Detected).',
        );
        $stage3 = array(
            'label'   => 'Firebase Project ID Verified',
            'status'  => 'blocked',
            'message' => 'Waiting for Stage 2 (JSON Validation).',
        );

        if ( ! $openssl_ok ) {
            $msg = 'PHP OpenSSL extension (openssl_sign / openssl_pkey_get_private) is not enabled on this server.';
            $issues[] = $msg;
        }

        // Stage 1: Resolve path, check open_basedir, verify file exists & is readable, read raw JSON safely
        $load_result = self::load_raw_service_account_file( $sa_path, $sa_source, $open_basedir );
        if ( is_wp_error( $load_result ) ) {
            $err               = $load_result->get_error_message();
            $stage1['status']  = 'fail';
            $stage1['message'] = $err;
            $issues[]          = $err;
        } else {
            $effective_path    = (string) $load_result['effective_path'];
            $realpath_bypassed = ! empty( $load_result['realpath_bypassed'] );

            $stage1['status']  = 'pass';
            $stage1['message'] = sprintf(
                'Service Account JSON loaded cleanly via %s (%d bytes)%s.',
                $sa_source,
                strlen( (string) $load_result['raw'] ),
                $realpath_bypassed ? ' — Hostinger realpath() compatibility mode active' : ''
            );

            // Security check: warn if inside WordPress webroot (public_html)
            if ( self::is_path_inside_webroot( $effective_path ) ) {
                $warnings[] = 'Security warning: Service Account JSON is inside the WordPress webroot (ABSPATH/public_html). Move it outside public_html with chmod 600 and update NETODAY_FIREBASE_SA_PATH in wp-config.php.';
            }

            // Stage 2: Strict JSON & Service Account schema + OpenSSL private key validation
            $parsed = self::parse_and_validate_service_account( (string) $load_result['raw'], $openssl_ok );
            if ( is_wp_error( $parsed ) ) {
                $err               = $parsed->get_error_message();
                $stage2['status']  = 'fail';
                $stage2['message'] = $err;
                $issues[]          = $err;
            } else {
                $credentials       = $parsed;
                $stage2['status']  = 'pass';
                $stage2['message'] = 'Valid Google Cloud service_account JSON with verified private key and OAuth token endpoint.';

                // Stage 3: Strict Firebase Project ID verification
                if ( '' === $project_id ) {
                    $err = 'Firebase Project ID is not configured. Define NETODAY_FIREBASE_PROJECT_ID in wp-config.php above wp-settings.php.';
                    $stage3['status']  = 'fail';
                    $stage3['message'] = $err;
                    $issues[]          = $err;
                } elseif ( $parsed['project_id'] !== $project_id ) {
                    $err = sprintf(
                        'Firebase Project ID mismatch: configured "%s" (%s), but Service Account JSON belongs to "%s".',
                        $project_id,
                        $project_source,
                        $parsed['project_id']
                    );
                    $stage3['status']  = 'fail';
                    $stage3['message'] = $err;
                    $issues[]          = $err;
                } else {
                    $stage3['status']  = 'pass';
                    $stage3['message'] = sprintf(
                        'Configured project "%s" (%s) matches the Service Account JSON project_id.',
                        $project_id,
                        $project_source
                    );
                }
            }
        }

        $local_ok = ( 'pass' === $stage1['status'] && 'pass' === $stage2['status'] && 'pass' === $stage3['status'] && $openssl_ok );

        return array(
            'local_ok'            => $local_ok,
            'project_id'          => $project_id,
            'project_source'      => $project_source,
            'sa_configured'       => ( '' !== $sa_path ),
            'sa_source'           => $sa_source,
            'openssl_ok'          => $openssl_ok,
            'open_basedir_active' => ! empty( $open_basedir['restricted'] ),
            'realpath_bypassed'   => $realpath_bypassed,
            'credentials'         => $credentials,
            'issues'              => $issues,
            'warnings'            => $warnings,
            'stages'              => array(
                'credentials_detected' => $stage1,
                'json_validated'       => $stage2,
                'project_verified'     => $stage3,
            ),
        );
    }

    /**
     * Hostinger-safe file detection & reading.
     *
     * Fixes the classic shared-hosting failure where `realpath()` returns `false` on execute-only
     * (`0711`) parent directories such as `/home`, AND detects `open_basedir` restrictions accurately.
     *
     * @param array<string, mixed> $open_basedir
     * @return array<string, mixed>|WP_Error
     */
    private static function load_raw_service_account_file( string $normalized_path, string $source, array $open_basedir ) {
        if ( '' === $normalized_path ) {
            return new WP_Error(
                'netoday_fcm_sa_missing',
                'NETODAY_FIREBASE_SA_PATH is not configured. Add define( \'NETODAY_FIREBASE_SA_PATH\', \'/home/USER/secure_keys/firebase-service-account.json\' ); in wp-config.php ABOVE "require_once ABSPATH . \'wp-settings.php\';".'
            );
        }

        // Must be an absolute filesystem path (Unix leading / or Windows drive)
        $is_unix_abs = ( '/' === $normalized_path[0] );
        $is_win_abs  = ( 1 === preg_match( '#^[A-Za-z]:/#', $normalized_path ) );
        if ( ! $is_unix_abs && ! $is_win_abs ) {
            return new WP_Error(
                'netoday_fcm_sa_relative',
                sprintf(
                    'Service Account path must be an absolute server path starting with "/". Received relative path via %s.',
                    $source
                )
            );
        }

        // Disallow parent traversal segments
        if ( 1 === preg_match( '#(^|/)\.\.(/|$)#', $normalized_path ) ) {
            return new WP_Error(
                'netoday_fcm_sa_traversal',
                'Service Account path must not contain ".." parent-directory traversal segments. Use a clean absolute path.'
            );
        }

        clearstatcache( true, $normalized_path );

        // Optional canonicalization: NEVER treat realpath() === false as fatal on Hostinger/CloudLinux
        $last_php_error    = '';
        $realpath_bypassed = false;
        $resolved_path     = self::run_capturing_php_error(
            static function () use ( $normalized_path ) {
                return realpath( $normalized_path );
            },
            $last_php_error
        );

        if ( is_string( $resolved_path ) && '' !== $resolved_path ) {
            $effective_path = Netoday_App_Manager::normalize_filesystem_path( $resolved_path );
        } else {
            $effective_path    = $normalized_path;
            $realpath_bypassed = true;
        }

        // Check file existence directly on $effective_path while capturing any open_basedir / OS warning
        $exists_err = '';
        $exists     = self::run_capturing_php_error(
            static function () use ( $effective_path ) {
                return file_exists( $effective_path );
            },
            $exists_err
        );

        $combined_err = '' !== $exists_err ? $exists_err : $last_php_error;

        if ( ! $exists ) {
            // Distinguish PHP open_basedir restriction from a genuinely missing file
            if ( ! empty( $open_basedir['blocked'] ) || false !== stripos( $combined_err, 'open_basedir' ) ) {
                $allowed_text = ! empty( $open_basedir['raw'] ) ? (string) $open_basedir['raw'] : '(host-restricted)';
                return new WP_Error(
                    'netoday_fcm_open_basedir',
                    sprintf(
                        'PHP open_basedir restriction is blocking access to the configured Service Account path. Allowed PHP open_basedir paths on this Hostinger server: %s. Fix securely (without moving into public_html or using chmod 777): either add the secure_keys folder to open_basedir in Hostinger hPanel -> PHP Configuration, OR place secure_keys in the private parent folder above public_html inside the allowed open_basedir (e.g., /home/u133227936/domains/netoday.in/secure_keys/firebase-service-account.json with chmod 600) and update NETODAY_FIREBASE_SA_PATH.',
                        $allowed_text
                    )
                );
            }

            $parent_dir    = dirname( $effective_path );
            $parent_err    = '';
            $parent_exists = self::run_capturing_php_error(
                static function () use ( $parent_dir ) {
                    return is_dir( $parent_dir );
                },
                $parent_err
            );

            if ( ! $parent_exists ) {
                return new WP_Error(
                    'netoday_fcm_dir_missing',
                    sprintf(
                        'The Service Account parent directory could not be accessed by PHP (loaded from %s). Verify the exact path spelling, directory permissions (700 or 750 on secure_keys), and that NETODAY_FIREBASE_SA_PATH is defined ABOVE wp-settings.php in wp-config.php.%s',
                        $source,
                        '' !== $combined_err ? ' PHP reported: ' . self::sanitize_os_error( $combined_err ) : ''
                    )
                );
            }

            return new WP_Error(
                'netoday_fcm_file_not_found',
                sprintf(
                    'Service Account JSON file was not found at the configured path (source: %s). Confirm the filename matches exactly (case-sensitive on Linux).%s',
                    $source,
                    '' !== $combined_err ? ' PHP reported: ' . self::sanitize_os_error( $combined_err ) : ''
                )
            );
        }

        // Verify it is a regular file (not a directory)
        $is_dir_err = '';
        $is_dir     = self::run_capturing_php_error(
            static function () use ( $effective_path ) {
                return is_dir( $effective_path );
            },
            $is_dir_err
        );
        if ( $is_dir ) {
            return new WP_Error(
                'netoday_fcm_is_dir',
                'NETODAY_FIREBASE_SA_PATH points to a directory instead of the firebase-service-account.json file.'
            );
        }

        $is_file_err = '';
        $is_file     = self::run_capturing_php_error(
            static function () use ( $effective_path ) {
                return is_file( $effective_path );
            },
            $is_file_err
        );
        if ( ! $is_file ) {
            return new WP_Error(
                'netoday_fcm_not_file',
                'Configured Service Account path exists but is not a regular file.'
            );
        }

        // Check readability and inspect ownership/permissions safely if unreadable
        $read_check_err = '';
        $is_readable    = self::run_capturing_php_error(
            static function () use ( $effective_path ) {
                return is_readable( $effective_path );
            },
            $read_check_err
        );

        if ( ! $is_readable ) {
            $perm_note = self::describe_permission_diagnostic( $effective_path );
            return new WP_Error(
                'netoday_fcm_unreadable',
                sprintf(
                    'Service Account JSON file exists, but the PHP process does not have read permission.%s Ensure the file is owned by the Hostinger PHP user with chmod 600 (never chmod 777).',
                    '' !== $perm_note ? ' ' . $perm_note : ''
                )
            );
        }

        // Read the file using file_get_contents(), with fopen() fallback if file_get_contents is disabled
        $read_err = '';
        $raw      = false;

        if ( function_exists( 'file_get_contents' ) ) {
            $raw = self::run_capturing_php_error(
                static function () use ( $effective_path ) {
                    // phpcs:ignore WordPress.WP.AlternativeFunctions.file_get_contents_file_get_contents
                    return file_get_contents( $effective_path );
                },
                $read_err
            );
        } elseif ( function_exists( 'fopen' ) ) {
            $raw = self::run_capturing_php_error(
                static function () use ( $effective_path ) {
                    // phpcs:ignore WordPress.WP.AlternativeFunctions.file_system_operations_fopen
                    $handle = fopen( $effective_path, 'rb' );
                    if ( false === $handle ) {
                        return false;
                    }
                    $contents = stream_get_contents( $handle );
                    // phpcs:ignore WordPress.WP.AlternativeFunctions.file_system_operations_fclose
                    fclose( $handle );
                    return $contents;
                },
                $read_err
            );
        }

        if ( false === $raw || ! is_string( $raw ) ) {
            return new WP_Error(
                'netoday_fcm_read_failed',
                sprintf(
                    'Service Account JSON file was detected but PHP failed to read its contents.%s',
                    '' !== $read_err ? ' PHP reported: ' . self::sanitize_os_error( $read_err ) : ''
                )
            );
        }

        if ( '' === trim( $raw ) ) {
            return new WP_Error(
                'netoday_fcm_sa_empty',
                'Service Account JSON file is empty (0 bytes). Re-download the private key JSON from Firebase Console.'
            );
        }

        return array(
            'raw'               => $raw,
            'effective_path'    => $effective_path,
            'realpath_bypassed' => $realpath_bypassed,
        );
    }

    /**
     * Parses and validates the Service Account JSON structure and OpenSSL private key.
     * Never includes private_key or client_email in any error message.
     *
     * @return array<string, string>|WP_Error
     */
    private static function parse_and_validate_service_account( string $raw, bool $openssl_ok ) {
        // Strip UTF-8 BOM if present (common when files are opened/saved in Windows editors)
        $clean_raw = (string) preg_replace( '/^\xEF\xBB\xBF/', '', $raw );
        $data      = json_decode( $clean_raw, true );

        if ( JSON_ERROR_NONE !== json_last_error() || ! is_array( $data ) ) {
            return new WP_Error(
                'netoday_fcm_sa_json',
                'Service Account file is not valid JSON (' . json_last_error_msg() . '). Ensure the file was uploaded intact without truncation.'
            );
        }

        $required_fields = array( 'type', 'project_id', 'private_key', 'client_email', 'token_uri' );
        $missing         = array();
        foreach ( $required_fields as $field ) {
            if ( ! isset( $data[ $field ] ) || ! is_string( $data[ $field ] ) || '' === trim( $data[ $field ] ) ) {
                $missing[] = $field;
            }
        }
        if ( ! empty( $missing ) ) {
            return new WP_Error(
                'netoday_fcm_sa_fields',
                'Service Account JSON is missing required field(s): ' . implode( ', ', $missing ) . '.'
            );
        }

        if ( 'service_account' !== trim( $data['type'] ) ) {
            return new WP_Error(
                'netoday_fcm_sa_type',
                'Invalid JSON credential type. Expected "type": "service_account" from Firebase Service Accounts (not google-services.json).'
            );
        }

        $sa_project_id = trim( $data['project_id'] );
        if ( 1 !== preg_match( '/^[a-z][a-z0-9\-]{4,29}$/', $sa_project_id ) ) {
            return new WP_Error(
                'netoday_fcm_sa_project_format',
                'Service Account JSON contains an invalid project_id format.'
            );
        }

        $client_email = trim( $data['client_email'] );
        if ( ! is_email( $client_email ) || false === strpos( $client_email, 'gserviceaccount.com' ) ) {
            return new WP_Error(
                'netoday_fcm_sa_email',
                'Service Account JSON contains an invalid Google service account client_email.'
            );
        }

        $token_uri   = trim( $data['token_uri'] );
        $parsed_uri  = wp_parse_url( $token_uri );
        $uri_scheme  = isset( $parsed_uri['scheme'] ) ? strtolower( (string) $parsed_uri['scheme'] ) : '';
        $uri_host    = isset( $parsed_uri['host'] ) ? strtolower( (string) $parsed_uri['host'] ) : '';
        if ( 'https' !== $uri_scheme || ! in_array( $uri_host, self::ALLOWED_TOKEN_HOSTS, true ) ) {
            return new WP_Error(
                'netoday_fcm_sa_token_uri',
                'Service Account JSON token_uri must be an HTTPS Google OAuth endpoint (https://oauth2.googleapis.com/token).'
            );
        }

        // Support literal "\n" sequences if key was double-escaped during copy/paste
        $private_key = str_replace( '\\n', "\n", $data['private_key'] );
        if ( false === strpos( $private_key, '-----BEGIN' ) || false === strpos( $private_key, 'PRIVATE KEY-----' ) ) {
            return new WP_Error(
                'netoday_fcm_sa_key_format',
                'Service Account private_key is not in valid PEM format.'
            );
        }

        if ( $openssl_ok ) {
            $key_handle = openssl_pkey_get_private( $private_key );
            if ( false === $key_handle ) {
                return new WP_Error(
                    'netoday_fcm_sa_key_invalid',
                    'OpenSSL could not parse the service account private_key. Re-generate and upload a fresh Service Account JSON key.'
                );
            }
            if ( PHP_VERSION_ID < 80000 && is_resource( $key_handle ) ) {
                openssl_pkey_free( $key_handle );
            }
        }

        return array(
            'type'         => 'service_account',
            'project_id'   => $sa_project_id,
            'private_key'  => $private_key,
            'client_email' => $client_email,
            'token_uri'    => $token_uri,
        );
    }

    /**
     * Exchanges a server-signed RS256 Service Account JWT for a cached OAuth 2.0 Bearer token.
     *
     * @param array<string, string> $sa
     * @return string|WP_Error
     */
    private static function request_oauth2_token_from_credentials( array $sa, string $project_id, bool $force_refresh = false ) {
        $cache_key = self::token_transient_key( $project_id );
        if ( ! $force_refresh ) {
            $cached = get_transient( $cache_key );
            if ( is_string( $cached ) && '' !== $cached ) {
                return $cached;
            }
        }

        if ( ! function_exists( 'openssl_sign' ) ) {
            return new WP_Error( 'netoday_fcm_openssl', 'PHP OpenSSL extension is required for OAuth 2.0 JWT signing.' );
        }

        $token_uri = ! empty( $sa['token_uri'] ) ? $sa['token_uri'] : self::DEFAULT_OAUTH_URL;
        $now       = time();
        $header    = self::base64url( wp_json_encode( array( 'alg' => 'RS256', 'typ' => 'JWT' ) ) );
        $claims    = self::base64url(
            wp_json_encode(
                array(
                    'iss'   => $sa['client_email'],
                    'scope' => self::FCM_SCOPE,
                    'aud'   => $token_uri,
                    'iat'   => $now,
                    'exp'   => $now + 3600,
                )
            )
        );

        $signature = '';
        $signed    = openssl_sign( $header . '.' . $claims, $signature, $sa['private_key'], OPENSSL_ALGO_SHA256 );
        if ( ! $signed ) {
            return new WP_Error( 'netoday_fcm_sign_failed', 'OpenSSL failed to sign the OAuth 2.0 JWT using the service account private key.' );
        }

        $assertion = $header . '.' . $claims . '.' . self::base64url( $signature );

        $response = wp_remote_post(
            $token_uri,
            array(
                'timeout' => 15,
                'headers' => array(
                    'Content-Type' => 'application/x-www-form-urlencoded',
                ),
                'body'    => array(
                    'grant_type' => 'urn:ietf:params:oauth:grant-type:jwt-bearer',
                    'assertion'  => $assertion,
                ),
            )
        );

        if ( is_wp_error( $response ) ) {
            return new WP_Error(
                'netoday_fcm_oauth_http',
                'Google OAuth 2.0 HTTPS request failed: ' . $response->get_error_message()
            );
        }

        $code = (int) wp_remote_retrieve_response_code( $response );
        $body = json_decode( (string) wp_remote_retrieve_body( $response ), true );

        if ( 200 !== $code || ! is_array( $body ) || empty( $body['access_token'] ) ) {
            $error_code = is_array( $body ) && ! empty( $body['error'] ) ? (string) $body['error'] : ( 'HTTP ' . $code );
            $error_desc = is_array( $body ) && ! empty( $body['error_description'] ) ? (string) $body['error_description'] : '';
            $hint       = '';

            if ( 'invalid_grant' === $error_code ) {
                $hint = ' (Check Hostinger server UTC clock sync or confirm this service account key has not been revoked/deleted in Google Cloud IAM.)';
            } elseif ( 'invalid_client' === $error_code || 'unauthorized_client' === $error_code ) {
                $hint = ' (Confirm the service account exists and is enabled in Google Cloud IAM.)';
            }

            $detail = '' !== $error_desc ? sprintf( '%s — %s', $error_code, $error_desc ) : $error_code;
            return new WP_Error(
                'netoday_fcm_oauth_rejected',
                'Google OAuth 2.0 token exchange failed: ' . $detail . $hint
            );
        }

        $expires_in = isset( $body['expires_in'] ) ? (int) $body['expires_in'] : 3600;
        $ttl        = max( 300, min( 3300, $expires_in - 300 ) );
        set_transient( $cache_key, (string) $body['access_token'], $ttl );

        return (string) $body['access_token'];
    }

    /**
     * Executes an HTTPS POST to the FCM HTTP v1 API.
     *
     * @param array<string, mixed> $payload
     * @return array<string, mixed>|WP_Error
     */
    private static function post_fcm_request( string $endpoint, string $access_token, array $payload ) {
        $response = wp_remote_post(
            $endpoint,
            array(
                'timeout' => 15,
                'headers' => array(
                    'Authorization' => 'Bearer ' . $access_token,
                    'Content-Type'  => 'application/json; charset=utf-8',
                ),
                'body'    => wp_json_encode( $payload ),
            )
        );

        if ( is_wp_error( $response ) ) {
            return $response;
        }

        $http_code = (int) wp_remote_retrieve_response_code( $response );
        $raw_body  = (string) wp_remote_retrieve_body( $response );
        $decoded   = json_decode( $raw_body, true );

        return array(
            'http_code' => $http_code,
            'raw_body'  => $raw_body,
            'decoded'   => is_array( $decoded ) ? $decoded : array(),
        );
    }

    /**
     * Formats FCM HTTP v1 error responses cleanly for admins & logs (never leaks tokens/keys).
     *
     * @param array<string, mixed> $decoded
     */
    private static function format_fcm_http_error( int $http_code, array $decoded, string $raw_body, string $project_id ): string {
        $message = isset( $decoded['error']['message'] ) ? (string) $decoded['error']['message'] : '';
        $status  = isset( $decoded['error']['status'] ) ? (string) $decoded['error']['status'] : (string) $http_code;

        if ( 401 === $http_code ) {
            return sprintf(
                'FCM HTTP v1 rejected authorization (401 %s): %s. Verify service account credentials and server time.',
                $status,
                '' !== $message ? $message : 'Invalid or expired OAuth 2.0 Bearer token'
            );
        }

        if ( 403 === $http_code ) {
            if ( false !== stripos( $message, 'has not been used' ) || false !== stripos( $message, 'disabled' ) ) {
                return sprintf(
                    'Firebase Cloud Messaging API (V1) is disabled on project %s (HTTP 403). Enable it in Google Cloud Console -> APIs & Services -> Firebase Cloud Messaging API.',
                    $project_id
                );
            }
            return sprintf(
                'IAM Permission Denied (HTTP 403 %s): %s. Grant the service account the "Firebase Cloud Messaging API Admin" (roles/firebasecloudmessaging.admin) role in Google Cloud IAM.',
                $status,
                '' !== $message ? $message : 'Service account lacks cloudmessaging.messages.create permission'
            );
        }

        if ( 404 === $http_code ) {
            return sprintf(
                'FCM HTTP v1 resource not found (HTTP 404 %s): %s. Verify project "%s" exists or the target device token is still registered.',
                $status,
                '' !== $message ? $message : 'Not Found',
                $project_id
            );
        }

        if ( '' !== $message ) {
            return sprintf( '%s (HTTP %d / %s)', $message, $http_code, $status );
        }

        $clean_raw = trim( wp_strip_all_tags( $raw_body ) );
        return '' !== $clean_raw
            ? sprintf( 'HTTP %d: %s', $http_code, mb_substr( $clean_raw, 0, 220 ) )
            : sprintf( 'Unknown FCM HTTP v1 API error (HTTP %d).', $http_code );
    }

    /**
     * Inspects PHP open_basedir restriction relative to the configured path.
     *
     * @return array<string, mixed>
     */
    private static function inspect_open_basedir( string $normalized_path ): array {
        $raw = trim( (string) ini_get( 'open_basedir' ) );
        if ( '' === $raw ) {
            return array(
                'restricted'   => false,
                'blocked'      => false,
                'raw'          => '',
                'allowed_dirs' => array(),
            );
        }

        $parts   = explode( PATH_SEPARATOR, $raw );
        $allowed = array();
        foreach ( $parts as $dir ) {
            $clean = Netoday_App_Manager::normalize_filesystem_path( $dir );
            if ( '' !== $clean ) {
                $allowed[] = $clean;
            }
        }

        $blocked = false;
        if ( '' !== $normalized_path && ! empty( $allowed ) ) {
            $matched = false;
            foreach ( $allowed as $prefix ) {
                if ( '/' === $prefix ) {
                    $matched = true;
                    break;
                }
                if ( $normalized_path === $prefix || 0 === strpos( $normalized_path, $prefix . '/' ) ) {
                    $matched = true;
                    break;
                }
            }
            $blocked = ! $matched;
        }

        return array(
            'restricted'   => true,
            'blocked'      => $blocked,
            'raw'          => $raw,
            'allowed_dirs' => $allowed,
        );
    }

    /**
     * Checks whether the service account file sits inside WordPress webroot (ABSPATH / public_html).
     */
    private static function is_path_inside_webroot( string $effective_path ): bool {
        $abs_raw  = Netoday_App_Manager::normalize_filesystem_path( ABSPATH );
        $abs_real = realpath( ABSPATH );
        $abs_norm = ( is_string( $abs_real ) && '' !== $abs_real )
            ? Netoday_App_Manager::normalize_filesystem_path( $abs_real )
            : $abs_raw;

        if ( '' === $abs_norm ) {
            return false;
        }

        return 0 === strpos( $effective_path, rtrim( $abs_norm, '/' ) . '/' );
    }

    /**
     * Builds a safe permission/ownership diagnostic string when a file exists but is unreadable.
     */
    private static function describe_permission_diagnostic( string $path ): string {
        $parts = array();
        $err   = '';
        $perms = self::run_capturing_php_error(
            static function () use ( $path ) {
                return fileperms( $path );
            },
            $err
        );
        if ( is_int( $perms ) ) {
            $parts[] = 'Permissions: ' . substr( sprintf( '%o', $perms ), -4 );
        }

        if ( function_exists( 'posix_geteuid' ) ) {
            $owner_err = '';
            $owner_uid = self::run_capturing_php_error(
                static function () use ( $path ) {
                    return fileowner( $path );
                },
                $owner_err
            );
            $php_uid = posix_geteuid();
            if ( is_int( $owner_uid ) && is_int( $php_uid ) && $owner_uid !== $php_uid ) {
                $parts[] = sprintf( 'Owner UID (%d) differs from PHP worker UID (%d)', $owner_uid, $php_uid );
            }
        }

        return ! empty( $parts ) ? '[' . implode( '; ', $parts ) . '].' : '';
    }

    /**
     * Executes a filesystem callback while capturing any PHP warning without leaking to output.
     *
     * @param callable $callback
     * @return mixed
     */
    private static function run_capturing_php_error( callable $callback, string &$captured_error ) {
        $captured_error = '';
        set_error_handler(
            static function ( int $errno, string $errstr ) use ( &$captured_error ): bool {
                $captured_error = $errstr;
                return true;
            }
        );

        try {
            return $callback();
        } finally {
            restore_error_handler();
        }
    }

    private static function sanitize_os_error( string $error ): string {
        $clean = trim( wp_strip_all_tags( $error ) );
        return mb_substr( $clean, 0, 220 );
    }

    private static function build_fcm_endpoint( string $project_id ): string {
        return sprintf(
            'https://fcm.googleapis.com/v1/projects/%s/messages:send',
            rawurlencode( $project_id )
        );
    }

    private static function token_transient_key( string $project_id ): string {
        return self::TOKEN_TRANSIENT_PREFIX . substr( hash( 'sha256', $project_id ), 0, 12 );
    }

    /**
     * Logs a failed push delivery attempt and returns a standardized error result array.
     *
     * @return array<string, mixed>
     */
    private static function fail_and_log(
        int $post_id,
        string $notification_type,
        string $event_id,
        string $target_type,
        string $target_value,
        string $category,
        string $title,
        string $body,
        string $article_url,
        int $http_code,
        string $error_message
    ): array {
        Netoday_Logger::log_delivery(
            array(
                'post_id'       => $post_id,
                'event_type'    => $notification_type,
                'event_id'      => $event_id,
                'target_type'   => $target_type,
                'target_value'  => $target_value,
                'category'      => $category,
                'title'         => $title,
                'body'          => $body,
                'article_url'   => $article_url,
                'status'        => 'failed',
                'http_code'     => $http_code,
                'error_message' => $error_message,
            )
        );

        return array(
            'success'        => false,
            'http_code'      => $http_code,
            'fcm_message_id' => '',
            'error'          => $error_message,
            'event_id'       => $event_id,
        );
    }

    private static function base64url( string $data ): string {
        return rtrim( strtr( base64_encode( $data ), '+/', '-_' ), '=' );
    }
}
