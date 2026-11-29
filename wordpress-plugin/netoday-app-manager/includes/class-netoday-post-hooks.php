<?php
/**
 * Automatic WordPress post publication & meaningful-update notification engine,
 * plus Post Editor meta box controls (compatible with Block Editor & Classic Editor).
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_Post_Hooks {

    private const META_FORCE_SEND      = '_netoday_am_force_send';
    private const META_SUPPRESS_AUTO   = '_netoday_am_suppress_auto';
    private const META_CATEGORY        = '_netoday_am_category';
    private const META_CUSTOM_TITLE    = '_netoday_am_custom_title';
    private const META_CUSTOM_BODY     = '_netoday_am_custom_body';
    private const META_PUBLISHED_SENT  = '_netoday_am_published_sent';
    private const META_LAST_SENT_AT    = '_netoday_am_last_sent_at';
    private const META_LAST_EVENT_TYPE = '_netoday_am_last_event_type';
    private const META_LAST_STATUS     = '_netoday_am_last_status';
    private const META_LAST_MESSAGE_ID = '_netoday_am_last_message_id';
    private const META_LAST_ERROR      = '_netoday_am_last_error';
    private const META_LAST_FINGERPRINT= '_netoday_am_last_fingerprint';

    /**
     * Per-request captured events keyed by post ID.
     *
     * @var array<int, array<string, mixed>>
     */
    private static array $pending_events = array();

    public static function init(): void {
        add_action( 'add_meta_boxes', array( __CLASS__, 'register_meta_box' ) );
        add_action( 'save_post_post', array( __CLASS__, 'save_meta_box' ), 10, 2 );

        // Capture exact status transitions & before/after diffs
        add_action( 'transition_post_status', array( __CLASS__, 'capture_status_transition' ), 10, 3 );
        add_action( 'post_updated', array( __CLASS__, 'capture_post_update' ), 10, 3 );

        // Dispatch AFTER taxonomies, featured image, and meta boxes are saved (WP 5.6+)
        add_action( 'wp_after_insert_post', array( __CLASS__, 'handle_after_insert_post' ), 20, 4 );
    }

    public static function register_meta_box(): void {
        add_meta_box(
            'netoday_app_manager_post_box',
            'NEToday Android Push Alert',
            array( __CLASS__, 'render_meta_box' ),
            'post',
            'side',
            'high'
        );
    }

    public static function render_meta_box( WP_Post $post ): void {
        wp_nonce_field( 'netoday_am_post_meta_action', 'netoday_am_post_meta_nonce' );

        $force_send    = (bool) get_post_meta( $post->ID, self::META_FORCE_SEND, true );
        $suppress_auto = (bool) get_post_meta( $post->ID, self::META_SUPPRESS_AUTO, true );
        $selected_cat  = (string) get_post_meta( $post->ID, self::META_CATEGORY, true );
        $custom_title  = (string) get_post_meta( $post->ID, self::META_CUSTOM_TITLE, true );
        $custom_body   = (string) get_post_meta( $post->ID, self::META_CUSTOM_BODY, true );
        $last_sent_at  = (string) get_post_meta( $post->ID, self::META_LAST_SENT_AT, true );
        $last_type     = (string) get_post_meta( $post->ID, self::META_LAST_EVENT_TYPE, true );
        $last_status   = (string) get_post_meta( $post->ID, self::META_LAST_STATUS, true );
        $last_error    = (string) get_post_meta( $post->ID, self::META_LAST_ERROR, true );
        $settings      = Netoday_App_Manager::get_settings();
        ?>
        <div class="netoday-metabox">
            <?php if ( '' !== $last_sent_at ) : ?>
                <div style="padding:8px 10px;border-radius:6px;margin-bottom:10px;background:<?php echo 'success' === $last_status ? '#ecfdf5' : '#fef2f2'; ?>;border:1px solid <?php echo 'success' === $last_status ? '#a7f3d0' : '#fecaca'; ?>;">
                    <strong style="color:<?php echo 'success' === $last_status ? '#065f46' : '#991b1b'; ?>;">
                        <?php echo 'success' === $last_status ? 'Last Alert Delivered' : 'Last Alert Failed'; ?>
                    </strong><br />
                    <span style="font-size:12px;color:#334155;">
                        <?php echo esc_html( $last_sent_at ); ?> (<?php echo esc_html( $last_type ?: 'auto' ); ?>)
                    </span>
                    <?php if ( 'failed' === $last_status && '' !== $last_error ) : ?>
                        <div style="margin-top:4px;font-size:11px;color:#b91c1c;word-break:break-word;">
                            <?php echo esc_html( $last_error ); ?>
                        </div>
                    <?php endif; ?>
                </div>
            <?php endif; ?>

            <p style="margin-top:0;">
                <label style="display:flex;gap:6px;align-items:flex-start;">
                    <input type="checkbox" name="netoday_am_force_send" value="1" <?php checked( $force_send ); ?> />
                    <span><strong>Send push notification on Save / Update</strong><br />
                        <small style="color:#64748b;">Manually force an alert when saving this published post.</small>
                    </span>
                </label>
            </p>

            <p>
                <label style="display:flex;gap:6px;align-items:flex-start;">
                    <input type="checkbox" name="netoday_am_suppress_auto" value="1" <?php checked( $suppress_auto ); ?> />
                    <span>Skip automatic push on this save</span>
                </label>
            </p>

            <p>
                <label for="netoday_am_category"><strong>Notification Category</strong></label><br />
                <select id="netoday_am_category" name="netoday_am_category" style="width:100%;margin-top:4px;">
                    <option value=""><?php esc_html_e( 'Auto-detect from WordPress categories', 'netoday-app-manager' ); ?></option>
                    <?php foreach ( Netoday_Categories::category_topics() as $key => $meta ) : ?>
                        <option value="<?php echo esc_attr( $key ); ?>" <?php selected( $selected_cat, $key ); ?>>
                            <?php echo esc_html( $meta['label'] ); ?>
                        </option>
                    <?php endforeach; ?>
                </select>
            </p>

            <p>
                <label for="netoday_am_custom_title"><strong>Custom Title (optional)</strong></label><br />
                <input
                    type="text"
                    id="netoday_am_custom_title"
                    name="netoday_am_custom_title"
                    value="<?php echo esc_attr( $custom_title ); ?>"
                    maxlength="120"
                    style="width:100%;margin-top:4px;"
                    placeholder="<?php echo esc_attr( (string) ( $settings['default_title'] ?? NETODAY_AM_DEFAULT_TITLE ) ); ?>"
                />
            </p>

            <p>
                <label for="netoday_am_custom_body"><strong>Custom Body (optional)</strong></label><br />
                <textarea
                    id="netoday_am_custom_body"
                    name="netoday_am_custom_body"
                    rows="2"
                    maxlength="240"
                    style="width:100%;margin-top:4px;"
                    placeholder="Defaults to published article title"
                ><?php echo esc_textarea( $custom_body ); ?></textarea>
            </p>

            <p style="margin-bottom:0;font-size:11px;color:#64748b;">
                Auto-Publish: <strong><?php echo ! empty( $settings['auto_enabled'] ) && ! empty( $settings['new_post_enabled'] ) ? 'ON' : 'OFF'; ?></strong>
                &bull;
                Auto-Update: <strong><?php echo ! empty( $settings['auto_enabled'] ) && ! empty( $settings['post_update_enabled'] ) ? 'ON' : 'OFF'; ?></strong>
            </p>
        </div>
        <?php
    }

    public static function save_meta_box( int $post_id, WP_Post $post ): void {
        if ( self::should_ignore_post( $post ) ) {
            return;
        }
        if ( ! isset( $_POST['netoday_am_post_meta_nonce'] ) ) {
            return;
        }
        $nonce = sanitize_text_field( wp_unslash( $_POST['netoday_am_post_meta_nonce'] ) );
        if ( ! wp_verify_nonce( $nonce, 'netoday_am_post_meta_action' ) ) {
            return;
        }
        if ( ! current_user_can( 'publish_posts', $post_id ) ) {
            return;
        }

        $force_send    = isset( $_POST['netoday_am_force_send'] ) ? '1' : '';
        $suppress_auto = isset( $_POST['netoday_am_suppress_auto'] ) ? '1' : '';

        update_post_meta( $post_id, self::META_FORCE_SEND, $force_send );
        update_post_meta( $post_id, self::META_SUPPRESS_AUTO, $suppress_auto );

        $category = isset( $_POST['netoday_am_category'] )
            ? sanitize_key( wp_unslash( $_POST['netoday_am_category'] ) )
            : '';
        if ( '' !== $category && ! Netoday_Categories::is_valid_topic( $category ) ) {
            $category = '';
        }
        update_post_meta( $post_id, self::META_CATEGORY, $category );

        if ( isset( $_POST['netoday_am_custom_title'] ) ) {
            update_post_meta(
                $post_id,
                self::META_CUSTOM_TITLE,
                mb_substr( sanitize_text_field( wp_unslash( $_POST['netoday_am_custom_title'] ) ), 0, 120 )
            );
        }
        if ( isset( $_POST['netoday_am_custom_body'] ) ) {
            update_post_meta(
                $post_id,
                self::META_CUSTOM_BODY,
                mb_substr( sanitize_textarea_field( wp_unslash( $_POST['netoday_am_custom_body'] ) ), 0, 240 )
            );
        }

        // Handle Gutenberg meta-box-loader second request when editor checked "Force send" on a published post
        if ( '1' === $force_send && 'publish' === $post->post_status && isset( $_REQUEST['meta-box-loader'] ) ) {
            self::dispatch_for_post( $post, 'manual', true );
        }
    }

    /**
     * Hook A: transition_post_status — detects draft/scheduled/pending -> publish transitions.
     */
    public static function capture_status_transition( string $new_status, string $old_status, WP_Post $post ): void {
        if ( self::should_ignore_post( $post ) ) {
            return;
        }
        if ( 'publish' !== $new_status ) {
            return;
        }

        if ( 'publish' !== $old_status ) {
            self::$pending_events[ $post->ID ] = array(
                'type'       => 'new_post',
                'old_status' => $old_status,
                'new_status' => $new_status,
                'diff_found' => true,
            );
        }
    }

    /**
     * Hook B: post_updated — detects meaningful content changes on already-published posts.
     */
    public static function capture_post_update( int $post_id, WP_Post $post_after, WP_Post $post_before ): void {
        if ( self::should_ignore_post( $post_after ) ) {
            return;
        }
        // Only handle updates to ALREADY published posts here; new publications are handled by transition_post_status
        if ( 'publish' !== $post_before->post_status || 'publish' !== $post_after->post_status ) {
            return;
        }
        if ( isset( self::$pending_events[ $post_id ] ) && 'new_post' === self::$pending_events[ $post_id ]['type'] ) {
            return;
        }

        $meaningful_change = self::has_meaningful_post_change( $post_before, $post_after );
        self::$pending_events[ $post_id ] = array(
            'type'       => 'post_update',
            'old_status' => $post_before->post_status,
            'new_status' => $post_after->post_status,
            'diff_found' => $meaningful_change,
        );
    }

    /**
     * Fires AFTER post, taxonomies, and meta are completely saved.
     */
    public static function handle_after_insert_post( int $post_id, WP_Post $post, bool $update, ?WP_Post $post_before ): void {
        if ( self::should_ignore_post( $post ) ) {
            return;
        }
        if ( 'publish' !== $post->post_status ) {
            return;
        }

        $captured = self::$pending_events[ $post_id ] ?? null;
        unset( self::$pending_events[ $post_id ] );

        $force_send    = (bool) get_post_meta( $post_id, self::META_FORCE_SEND, true );
        $suppress_auto = (bool) get_post_meta( $post_id, self::META_SUPPRESS_AUTO, true );
        $settings      = Netoday_App_Manager::get_settings();

        // 1. Editor explicitly checked "Send push notification on Save / Update"
        if ( $force_send ) {
            $event_type = ( null !== $captured && 'new_post' === $captured['type'] ) ? 'new_post' : 'post_update';
            self::dispatch_for_post( $post, $event_type, true );
            return;
        }

        // 2. Editor explicitly suppressed automatic push for this save
        if ( $suppress_auto ) {
            update_post_meta( $post_id, self::META_SUPPRESS_AUTO, '' );
            return;
        }

        // 3. Respect Master Automatic Notifications toggle
        if ( empty( $settings['auto_enabled'] ) ) {
            return;
        }

        if ( null === $captured ) {
            return;
        }

        // 4A. New post publication (draft / scheduled / pending -> publish)
        if ( 'new_post' === $captured['type'] ) {
            if ( empty( $settings['new_post_enabled'] ) ) {
                return;
            }
            // Guarantee a post never fires two "new_post" notifications even if briefly unpublished & republished
            if ( get_post_meta( $post_id, self::META_PUBLISHED_SENT, true ) ) {
                return;
            }
            self::dispatch_for_post( $post, 'new_post', false );
            return;
        }

        // 4B. Existing published post meaningful update
        if ( 'post_update' === $captured['type'] ) {
            if ( empty( $settings['post_update_enabled'] ) ) {
                return;
            }

            $current_fingerprint = self::compute_post_fingerprint( $post );
            $previous_fingerprint = (string) get_post_meta( $post_id, self::META_LAST_FINGERPRINT, true );
            $meta_or_tax_changed = ( '' !== $previous_fingerprint && $previous_fingerprint !== $current_fingerprint );

            if ( empty( $captured['diff_found'] ) && ! $meta_or_tax_changed ) {
                return;
            }

            // If fingerprint matches the last pushed content, skip unchanged save
            if ( '' !== $previous_fingerprint && $previous_fingerprint === $current_fingerprint ) {
                return;
            }

            self::dispatch_for_post( $post, 'post_update', false );
        }
    }

    /**
     * Builds the notification payload, enforces atomic deduplication, and sends via FCM HTTP v1.
     *
     * @return array<string, mixed>|null
     */
    public static function dispatch_for_post( WP_Post $post, string $event_type, bool $is_manual_override = false ): ?array {
        $settings     = Netoday_App_Manager::get_settings();
        $fingerprint  = self::compute_post_fingerprint( $post );
        $cooldown_min = max( 0, min( 1440, absint( $settings['update_cooldown_minutes'] ?? 15 ) ) );

        // Build deterministic event ID for duplicate protection
        if ( 'new_post' === $event_type && ! $is_manual_override ) {
            $event_id = sprintf( 'wp_%d_new_post', $post->ID );
            $cooldown = 0;
        } elseif ( $is_manual_override ) {
            $event_id = Netoday_FCM_Client::generate_event_id( $post->ID, $event_type . '_manual' );
            $cooldown = 10; // Prevent double-click duplicate within 10s
        } else {
            $event_id = Netoday_FCM_Client::generate_event_id( $post->ID, 'post_update', $post->ID . '|' . $fingerprint );
            $cooldown = $cooldown_min * MINUTE_IN_SECONDS;
        }

        // Atomic duplicate protection in MySQL
        if ( ! Netoday_Logger::claim_event( $post->ID, $event_type, $event_id, $fingerprint, $cooldown ) ) {
            return null;
        }

        // Resolve target category topic
        $meta_category = Netoday_Categories::normalize_topic( (string) get_post_meta( $post->ID, self::META_CATEGORY, true ) );
        $fallback_cat  = (string) ( $settings['default_category'] ?? 'all_india_govt_jobs' );
        $category      = ( '' !== $meta_category && Netoday_Categories::is_valid_topic( $meta_category ) )
            ? $meta_category
            : Netoday_Categories::detect_category_for_post( $post, $fallback_cat );

        // Respect enabled category selections for automatic pushes (unless general_only or manual override)
        $enabled_categories = isset( $settings['enabled_categories'] ) && is_array( $settings['enabled_categories'] )
            ? $settings['enabled_categories']
            : array_keys( Netoday_Categories::category_topics() );
        $audience_mode = (string) ( $settings['audience_mode'] ?? 'general_and_category' );

        if ( ! $is_manual_override && 'general_only' !== $audience_mode && ! in_array( $category, $enabled_categories, true ) ) {
            Netoday_Logger::release_event( $event_id );
            return null;
        }

        // Build Notification Title & Body per specification:
        // Title: "NEToday – Latest Job Update" (or custom override)
        // Body: Published article title or suitable excerpt
        $custom_title = trim( (string) get_post_meta( $post->ID, self::META_CUSTOM_TITLE, true ) );
        $title        = '' !== $custom_title
            ? $custom_title
            : trim( (string) ( $settings['default_title'] ?? NETODAY_AM_DEFAULT_TITLE ) );
        if ( '' === $title ) {
            $title = NETODAY_AM_DEFAULT_TITLE;
        }

        $custom_body = trim( (string) get_post_meta( $post->ID, self::META_CUSTOM_BODY, true ) );
        if ( '' !== $custom_body ) {
            $body = $custom_body;
        } else {
            $article_title = html_entity_decode( wp_strip_all_tags( get_the_title( $post ) ), ENT_QUOTES, 'UTF-8' );
            if ( 'excerpt' === ( $settings['body_source'] ?? 'post_title' ) ) {
                $raw_excerpt = has_excerpt( $post )
                    ? $post->post_excerpt
                    : wp_trim_words( wp_strip_all_tags( $post->post_content ), 24, '…' );
                $clean_excerpt = html_entity_decode( wp_strip_all_tags( $raw_excerpt ), ENT_QUOTES, 'UTF-8' );
                $body = '' !== trim( $clean_excerpt ) ? $clean_excerpt : $article_title;
            } else {
                $body = $article_title;
            }
        }

        $permalink = get_permalink( $post->ID );
        $image_url = get_the_post_thumbnail_url( $post->ID, 'medium_large' );

        $result = Netoday_FCM_Client::send_notification(
            array(
                'post_id'           => $post->ID,
                'article_url'       => $permalink ? (string) $permalink : 'https://netoday.in/',
                'notification_type' => $event_type,
                'category'          => $category,
                'title'             => $title,
                'body'              => $body,
                'image_url'         => $image_url ? (string) $image_url : '',
                'timestamp'         => (string) time(),
                'event_id'          => $event_id,
                'target_mode'       => $audience_mode,
            )
        );

        // Always reset one-shot manual checkboxes after handling
        update_post_meta( $post->ID, self::META_FORCE_SEND, '' );
        update_post_meta( $post->ID, self::META_SUPPRESS_AUTO, '' );
        update_post_meta( $post->ID, self::META_LAST_SENT_AT, gmdate( 'Y-m-d H:i:s \U\T\C' ) );
        update_post_meta( $post->ID, self::META_LAST_EVENT_TYPE, $event_type );
        update_post_meta( $post->ID, self::META_LAST_FINGERPRINT, $fingerprint );

        if ( ! empty( $result['success'] ) ) {
            if ( 'new_post' === $event_type ) {
                update_post_meta( $post->ID, self::META_PUBLISHED_SENT, '1' );
            }
            update_post_meta( $post->ID, self::META_LAST_STATUS, 'success' );
            update_post_meta( $post->ID, self::META_LAST_MESSAGE_ID, (string) ( $result['fcm_message_id'] ?? '' ) );
            delete_post_meta( $post->ID, self::META_LAST_ERROR );
        } else {
            // Release event claim on failure so an admin can fix config and retry cleanly
            Netoday_Logger::release_event( $event_id );
            update_post_meta( $post->ID, self::META_LAST_STATUS, 'failed' );
            update_post_meta( $post->ID, self::META_LAST_ERROR, (string) ( $result['error'] ?? 'Unknown FCM error' ) );
        }

        return $result;
    }

    /**
     * Ignores autosaves, revisions, non-post types, trash, drafts, private, or bulk imports.
     */
    private static function should_ignore_post( WP_Post $post ): bool {
        if ( 'post' !== $post->post_type ) {
            return true;
        }
        if ( defined( 'DOING_AUTOSAVE' ) && DOING_AUTOSAVE ) {
            return true;
        }
        if ( wp_is_post_autosave( $post->ID ) || wp_is_post_revision( $post->ID ) ) {
            return true;
        }
        if ( in_array( $post->post_status, array( 'auto-draft', 'draft', 'pending', 'private', 'trash', 'inherit' ), true ) ) {
            return true;
        }
        if ( ! empty( $post->post_password ) ) {
            return true;
        }
        return false;
    }

    /**
     * Compares normalized previous vs. updated title, content, and excerpt.
     */
    private static function has_meaningful_post_change( WP_Post $before, WP_Post $after ): bool {
        $title_before   = self::normalize_text( $before->post_title );
        $title_after    = self::normalize_text( $after->post_title );
        if ( $title_before !== $title_after ) {
            return true;
        }

        $excerpt_before = self::normalize_text( $before->post_excerpt );
        $excerpt_after  = self::normalize_text( $after->post_excerpt );
        if ( $excerpt_before !== $excerpt_after ) {
            return true;
        }

        $content_before = self::normalize_text( $before->post_content );
        $content_after  = self::normalize_text( $after->post_content );
        if ( $content_before !== $content_after ) {
            return true;
        }

        return false;
    }

    /**
     * Computes a stable SHA-256 fingerprint across title, content, excerpt, featured image,
     * WordPress categories/tags, and relevant custom recruitment metadata.
     */
    private static function compute_post_fingerprint( WP_Post $post ): string {
        $cat_ids = wp_get_post_categories( $post->ID, array( 'fields' => 'ids' ) );
        sort( $cat_ids );
        $tag_ids = wp_get_post_tags( $post->ID, array( 'fields' => 'ids' ) );
        sort( $tag_ids );

        $thumb_id = (int) get_post_thumbnail_id( $post->ID );

        // Include public custom post meta (e.g. last_date, vacancy_count, apply_link) while ignoring internal WP/plugin keys
        $all_meta     = get_post_meta( $post->ID );
        $public_meta  = array();
        if ( is_array( $all_meta ) ) {
            foreach ( $all_meta as $meta_key => $meta_vals ) {
                if ( 0 === strpos( (string) $meta_key, '_' ) ) {
                    continue;
                }
                $public_meta[ $meta_key ] = $meta_vals;
            }
            ksort( $public_meta );
        }

        $canonical = wp_json_encode(
            array(
                'title'   => self::normalize_text( $post->post_title ),
                'excerpt' => self::normalize_text( $post->post_excerpt ),
                'content' => self::normalize_text( $post->post_content ),
                'thumb'   => $thumb_id,
                'cats'    => $cat_ids,
                'tags'    => $tag_ids,
                'meta'    => $public_meta,
            )
        );

        return hash( 'sha256', (string) $canonical );
    }

    private static function normalize_text( string $text ): string {
        $plain = html_entity_decode( wp_strip_all_tags( $text ), ENT_QUOTES, 'UTF-8' );
        $plain = preg_replace( '/\s+/u', ' ', $plain );
        return trim( (string) $plain );
    }
}
