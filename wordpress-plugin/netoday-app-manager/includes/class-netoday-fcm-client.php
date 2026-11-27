<?php
/**
 * Secure Firebase Cloud Messaging (FCM) HTTP v1 API client.
 *
 * - Authenticates strictly via Google OAuth 2.0 RS256 Service Account JWT.
 * - Never uses deprecated legacy FCM server keys.
 * - Never exposes private key material to clients, HTML, or logs.
 * - Supports FCM topic, FCM topic condition (prevents double delivery across general + category),
 *   and single-device registration token (for targeted testing).
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_FCM_Client {

    private const TOKEN_TRANSIENT_KEY = 'netoday_am_fcm_oauth_token_v2';
    private const OAUTH_TOKEN_URL     = 'https://oauth2.googleapis.com/token';
    private const FCM_SCOPE           = 'https://www.googleapis.com/auth/firebase.messaging';

    /**
     * Checks local configuration & security posture without making a network call.
     *
     * @return array<string, mixed>
     */
    public static function inspect_configuration(): array {
        $project_id = Netoday_App_Manager::get_project_id();
        $sa_path    = Netoday_App_Manager::get_service_account_path();
        $issues     = array();
        $warnings   = array();

        if ( ! function_exists( 'openssl_sign' ) ) {
            $issues[] = 'PHP OpenSSL extension is not enabled on this server.';
        }
        if ( '' === $project_id ) {
            $issues[] = 'Firebase Project ID is missing. Set NETODAY_FIREBASE_PROJECT_ID in wp-config.php.';
        }
        if ( '' === $sa_path ) {
            $issues[] = 'Firebase Service Account JSON path is not configured. Define NETODAY_FIREBASE_SA_PATH in wp-config.php.';
        } else {
            $real_sa  = realpath( $sa_path );
            $real_abs = realpath( ABSPATH );
            if ( false === $real_sa || ! is_file( $real_sa ) || ! is_readable( $real_sa ) ) {
                $issues[] = 'Service Account JSON file does not exist or is not readable by PHP.';
            } else {
                // Security check: warn loudly if credentials sit inside public webroot
                if ( false !== $real_abs && 0 === strpos( $real_sa, rtrim( $real_abs, DIRECTORY_SEPARATOR ) . DIRECTORY_SEPARATOR ) ) {
                    $warnings[] = 'Security warning: Service Account JSON is located inside WordPress webroot (ABSPATH). Move it outside public_html (e.g. /home/USER/secure_keys/firebase-service-account.json) and chmod 600.';
                }
                $parsed = self::read_service_account( $real_sa );
                if ( is_wp_error( $parsed ) ) {
                    $issues[] = $parsed->get_error_message();
                } else {
                    if ( ! empty( $parsed['project_id'] ) && '' !== $project_id && $parsed['project_id'] !== $project_id ) {
                        $warnings[] = sprintf(
                            'Project ID mismatch: configured "%s" but Service Account belongs to "%s".',
                            $project_id,
                            $parsed['project_id']
                        );
                    }
                }
            }
        }

        return array(
            'ready'        => empty( $issues ),
            'project_id'   => $project_id,
            'sa_configured'=> ( '' !== $sa_path ),
            'sa_source'    => defined( 'NETODAY_FIREBASE_SA_PATH' ) && '' !== trim( (string) NETODAY_FIREBASE_SA_PATH ) ? 'wp-config.php' : 'plugin_settings',
            'openssl_ok'   => function_exists( 'openssl_sign' ),
            'issues'       => $issues,
            'warnings'     => $warnings,
        );
    }

    /**
     * Performs a real OAuth 2.0 token exchange with Google to verify live Firebase connectivity.
     * Never returns a fake success.
     *
     * @return array<string, mixed>
     */
    public static function test_connection(): array {
        delete_transient( self::TOKEN_TRANSIENT_KEY );
        $config = self::inspect_configuration();
        if ( ! $config['ready'] ) {
            return array(
                'connected' => false,
                'message'   => implode( ' ', $config['issues'] ),
                'warnings'  => $config['warnings'],
            );
        }

        $token = self::get_oauth2_access_token( true );
        if ( is_wp_error( $token ) ) {
            return array(
                'connected' => false,
                'message'   => $token->get_error_message(),
                'warnings'  => $config['warnings'],
            );
        }

        return array(
            'connected' => true,
            'message'   => sprintf(
                'Connected to Firebase Cloud Messaging HTTP v1 API (Project: %s). OAuth 2.0 Bearer token verified.',
                $config['project_id']
            ),
            'warnings'  => $config['warnings'],
        );
    }

    /**
     * Dispatches a push notification via FCM HTTP v1 API and records the real result in MySQL logs.
     *
     * Expected $args:
     * - post_id (int)
     * - article_url (string)
     * - notification_type ('new_post' | 'post_update' | 'manual' | 'test')
     * - category (string, one of 10 category keys or 'netoday_all')
     * - title (string)
     * - body (string)
     * - image_url (string, optional)
     * - event_id (string, unique identifier)
     * - target_mode ('general_and_category' | 'general_only' | 'category_only' | 'token')
     * - device_token (string, required when target_mode === 'token')
     *
     * @param array<string, mixed> $args
     * @return array<string, mixed>
     */
    public static function send_notification( array $args ): array {
        $project_id        = Netoday_App_Manager::get_project_id();
        $post_id           = absint( $args['post_id'] ?? 0 );
        $article_url       = esc_url_raw( (string) ( $args['article_url'] ?? 'https://netoday.in/' ) );
        $notification_type = sanitize_key( (string) ( $args['notification_type'] ?? 'manual' ) );
        $category          = sanitize_key( (string) ( $args['category'] ?? 'all_india_govt_jobs' ) );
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
        if ( ! Netoday_Categories::is_valid_topic( $category ) ) {
            $category = Netoday_Categories::GENERAL_TOPIC;
        }

        // Build target routing (token vs topic vs combined condition)
        $message_target = array();
        $target_type    = 'topic';
        $target_value   = Netoday_Categories::GENERAL_TOPIC;
        $data_topic     = Netoday_Categories::GENERAL_TOPIC;

        if ( 'token' === $target_mode ) {
            if ( strlen( $device_token ) < 20 ) {
                $err = 'A valid Android FCM device registration token is required for direct token delivery.';
                Netoday_Logger::log_delivery(
                    array(
                        'post_id'       => $post_id,
                        'event_type'    => $notification_type,
                        'event_id'      => $event_id,
                        'target_type'   => 'token',
                        'target_value'  => '(invalid token)',
                        'category'      => $category,
                        'title'         => $title,
                        'body'          => $body,
                        'article_url'   => $article_url,
                        'status'        => 'failed',
                        'http_code'     => 0,
                        'error_message' => $err,
                    )
                );
                return array(
                    'success'        => false,
                    'http_code'      => 0,
                    'fcm_message_id' => '',
                    'error'          => $err,
                    'event_id'       => $event_id,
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
            // Best practice: FCM condition delivers ONCE to devices subscribed to general OR category topic
            $condition      = sprintf( "'%s' in topics || '%s' in topics", Netoday_Categories::GENERAL_TOPIC, $category );
            $message_target = array( 'condition' => $condition );
            $target_type    = 'condition';
            $target_value   = $condition;
            $data_topic     = $category;
        }

        if ( '' === $project_id ) {
            $err = 'Firebase Project ID is not configured.';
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
                    'http_code'     => 0,
                    'error_message' => $err,
                )
            );
            return array(
                'success'        => false,
                'http_code'      => 0,
                'fcm_message_id' => '',
                'error'          => $err,
                'event_id'       => $event_id,
            );
        }

        $access_token = self::get_oauth2_access_token();
        if ( is_wp_error( $access_token ) ) {
            $err = $access_token->get_error_message();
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
                    'http_code'     => 0,
                    'error_message' => $err,
                )
            );
            return array(
                'success'        => false,
                'http_code'      => 0,
                'fcm_message_id' => '',
                'error'          => $err,
                'event_id'       => $event_id,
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

        $endpoint = sprintf(
            'https://fcm.googleapis.com/v1/projects/%s/messages:send',
            rawurlencode( $project_id )
        );

        $response = wp_remote_post(
            $endpoint,
            array(
                'timeout' => 15,
                'headers' => array(
                    'Authorization' => 'Bearer ' . $access_token,
                    'Content-Type'  => 'application/json; charset=utf-8',
                ),
                'body'    => wp_json_encode( array( 'message' => $message ) ),
            )
        );

        if ( is_wp_error( $response ) ) {
            $err = 'HTTP request to FCM failed: ' . $response->get_error_message();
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
                    'http_code'     => 0,
                    'error_message' => $err,
                )
            );
            return array(
                'success'        => false,
                'http_code'      => 0,
                'fcm_message_id' => '',
                'error'          => $err,
                'event_id'       => $event_id,
            );
        }

        $http_code = (int) wp_remote_retrieve_response_code( $response );
        $raw_body  = (string) wp_remote_retrieve_body( $response );
        $decoded   = json_decode( $raw_body, true );

        // If Google rejected an expired/revoked cached token with 401, clear cache cleanly
        if ( 401 === $http_code ) {
            delete_transient( self::TOKEN_TRANSIENT_KEY );
        }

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

        $api_err = isset( $decoded['error']['message'] )
            ? sprintf( '%s (%s)', (string) $decoded['error']['message'], (string) ( $decoded['error']['status'] ?? $http_code ) )
            : ( '' !== $raw_body ? $raw_body : 'Unknown FCM HTTP v1 API error.' );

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
                'error_message' => $api_err,
            )
        );

        return array(
            'success'        => false,
            'http_code'      => $http_code,
            'fcm_message_id' => '',
            'error'          => $api_err,
            'event_id'       => $event_id,
        );
    }

    public static function generate_event_id( int $post_id, string $event_type, string $fingerprint = '' ): string {
        $suffix = '' !== $fingerprint
            ? substr( hash( 'sha256', $fingerprint ), 0, 16 )
            : bin2hex( random_bytes( 8 ) );
        return sprintf( 'wp_%d_%s_%s', $post_id, sanitize_key( $event_type ), $suffix );
    }

    /**
     * Exchanges a server-signed RS256 Service Account JWT for a 50-minute OAuth 2.0 access token.
     *
     * @return string|WP_Error
     */
    private static function get_oauth2_access_token( bool $force_refresh = false ) {
        if ( ! $force_refresh ) {
            $cached = get_transient( self::TOKEN_TRANSIENT_KEY );
            if ( is_string( $cached ) && '' !== $cached ) {
                return $cached;
            }
        }

        if ( ! function_exists( 'openssl_sign' ) ) {
            return new WP_Error( 'netoday_fcm_openssl', 'PHP OpenSSL extension is required for OAuth 2.0 JWT signing.' );
        }

        $sa_path = Netoday_App_Manager::get_service_account_path();
        if ( '' === $sa_path ) {
            return new WP_Error( 'netoday_fcm_sa_missing', 'Firebase Service Account JSON path is not configured.' );
        }

        $real_path = realpath( $sa_path );
        if ( false === $real_path || ! is_file( $real_path ) || ! is_readable( $real_path ) ) {
            return new WP_Error( 'netoday_fcm_sa_unreadable', 'Service Account JSON file could not be read at the configured path.' );
        }

        $sa = self::read_service_account( $real_path );
        if ( is_wp_error( $sa ) ) {
            return $sa;
        }

        $now    = time();
        $header = self::base64url( wp_json_encode( array( 'alg' => 'RS256', 'typ' => 'JWT' ) ) );
        $claims = self::base64url(
            wp_json_encode(
                array(
                    'iss'   => $sa['client_email'],
                    'scope' => self::FCM_SCOPE,
                    'aud'   => self::OAUTH_TOKEN_URL,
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
            self::OAUTH_TOKEN_URL,
            array(
                'timeout' => 15,
                'body'    => array(
                    'grant_type' => 'urn:ietf:params:oauth:grant-type:jwt-bearer',
                    'assertion'  => $assertion,
                ),
            )
        );

        if ( is_wp_error( $response ) ) {
            return new WP_Error( 'netoday_fcm_oauth_http', 'Google OAuth 2.0 request failed: ' . $response->get_error_message() );
        }

        $code = (int) wp_remote_retrieve_response_code( $response );
        $body = json_decode( (string) wp_remote_retrieve_body( $response ), true );

        if ( 200 !== $code || empty( $body['access_token'] ) ) {
            $detail = isset( $body['error_description'] )
                ? (string) $body['error_description']
                : (string) ( $body['error'] ?? ( 'HTTP ' . $code ) );
            return new WP_Error( 'netoday_fcm_oauth_rejected', 'Google OAuth 2.0 token exchange failed: ' . $detail );
        }

        $expires_in = isset( $body['expires_in'] ) ? (int) $body['expires_in'] : 3600;
        $ttl        = max( 300, min( 3300, $expires_in - 300 ) );
        set_transient( self::TOKEN_TRANSIENT_KEY, (string) $body['access_token'], $ttl );

        return (string) $body['access_token'];
    }

    /**
     * Reads and validates the Firebase Service Account JSON structure.
     *
     * @return array<string, mixed>|WP_Error
     */
    private static function read_service_account( string $real_path ) {
        // phpcs:ignore WordPress.WP.AlternativeFunctions.file_get_contents_file_get_contents
        $raw = file_get_contents( $real_path );
        if ( false === $raw || '' === trim( $raw ) ) {
            return new WP_Error( 'netoday_fcm_sa_empty', 'Service Account JSON file is empty or unreadable.' );
        }

        $data = json_decode( $raw, true );
        if ( ! is_array( $data ) ) {
            return new WP_Error( 'netoday_fcm_sa_json', 'Service Account file is not valid JSON.' );
        }
        if ( empty( $data['type'] ) || 'service_account' !== $data['type'] ) {
            return new WP_Error( 'netoday_fcm_sa_type', 'JSON file is not a Google Cloud service_account credential.' );
        }
        if ( empty( $data['client_email'] ) || empty( $data['private_key'] ) ) {
            return new WP_Error( 'netoday_fcm_sa_fields', 'Service Account JSON is missing client_email or private_key.' );
        }

        return $data;
    }

    private static function base64url( string $data ): string {
        return rtrim( strtr( base64_encode( $data ), '+/', '-_' ), '=' );
    }
}
