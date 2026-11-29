<?php
/**
 * Canonical NEToday notification categories, Firebase topic keys, Android channels,
 * and automatic WordPress taxonomy-to-topic resolver.
 */

if ( ! defined( 'ABSPATH' ) ) {
    exit;
}

final class Netoday_Categories {

    public const GENERAL_TOPIC        = 'netoday-all-updates';
    public const LEGACY_GENERAL_TOPIC = 'netoday_all';

    /**
     * The 10 category-specific Firebase topics subscribed by NEToday Android (NotificationTopic.kt).
     *
     * @return array<string, array<string, mixed>>
     */
    public static function category_topics(): array {
        return array(
            'tripura_govt_jobs'   => array(
                'label'    => 'Tripura Government Jobs',
                'channel'  => 'netoday_job_alerts',
                'keywords' => array( 'tripura', 'tpsc', 'trbt', 'agartala', 'ttaadc', 'tripura-govt-jobs', 'tripura-jobs', 'employment-tripura' ),
            ),
            'northeast_govt_jobs' => array(
                'label'    => 'Northeast Government Jobs',
                'channel'  => 'netoday_job_alerts',
                'keywords' => array( 'northeast', 'north-east', 'assam', 'apsc', 'meghalaya', 'manipur', 'mizoram', 'nagaland', 'arunachal', 'sikkim', 'northeast-govt-jobs', 'ne-jobs' ),
            ),
            'all_india_govt_jobs' => array(
                'label'    => 'All India Government Jobs',
                'channel'  => 'netoday_job_alerts',
                'keywords' => array( 'all-india', 'central-govt', 'central-government', 'railway', 'rrb', 'defence', 'army', 'navy', 'airforce', 'psu', 'govt-jobs', 'sarkari' ),
            ),
            'banking_jobs'        => array(
                'label'    => 'Banking Jobs',
                'channel'  => 'netoday_job_alerts',
                'keywords' => array( 'bank', 'banking', 'ibps', 'sbi', 'rbi', 'nabard', 'gramin-bank', 'banking-jobs' ),
            ),
            'ssc_upsc'            => array(
                'label'    => 'SSC and UPSC',
                'channel'  => 'netoday_job_alerts',
                'keywords' => array( 'ssc', 'upsc', 'cgl', 'chsl', 'mts', 'nda', 'cds', 'ias', 'ips', 'ssc-jobs', 'upsc-jobs' ),
            ),
            'admit_cards'         => array(
                'label'    => 'Admit Cards',
                'channel'  => 'netoday_exam_alerts',
                'keywords' => array( 'admit-card', 'admit-cards', 'hall-ticket', 'call-letter', 'exam-city' ),
            ),
            'results'             => array(
                'label'    => 'Results',
                'channel'  => 'netoday_exam_alerts',
                'keywords' => array( 'result', 'results', 'exam-result', 'merit-list', 'cut-off', 'cutoff', 'final-result' ),
            ),
            'answer_keys'         => array(
                'label'    => 'Answer Keys',
                'channel'  => 'netoday_exam_alerts',
                'keywords' => array( 'answer-key', 'answer-keys', 'provisional-key', 'response-sheet' ),
            ),
            'scholarships'        => array(
                'label'    => 'Scholarships',
                'channel'  => 'netoday_announcements',
                'keywords' => array( 'scholarship', 'scholarships', 'nsp', 'fellowship', 'stipend' ),
            ),
            'education_updates'   => array(
                'label'    => 'Education Updates',
                'channel'  => 'netoday_announcements',
                'keywords' => array( 'education', 'admission', 'syllabus', 'tbse', 'cbse', 'university', 'college', 'previous-year', 'pyq', 'notice' ),
            ),
        );
    }

    /**
     * All selectable topics including the general public topic.
     *
     * @return array<string, string>
     */
    public static function all_topic_labels(): array {
        $labels = array(
            self::GENERAL_TOPIC => 'NEToday All Updates (General Public Topic)',
        );
        foreach ( self::category_topics() as $key => $meta ) {
            $labels[ $key ] = $meta['label'];
        }
        return $labels;
    }

    /**
     * Normalizes a topic key, mapping legacy `netoday_all` cleanly to `netoday-all-updates`.
     */
    public static function normalize_topic( string $raw_topic ): string {
        $key = strtolower( trim( $raw_topic ) );
        if ( self::LEGACY_GENERAL_TOPIC === $key || self::GENERAL_TOPIC === $key ) {
            return self::GENERAL_TOPIC;
        }
        $clean = sanitize_key( $key );
        return array_key_exists( $clean, self::category_topics() ) ? $clean : '';
    }

    /**
     * Returns true if the given key is either the general topic or one of the 10 allowed categories.
     */
    public static function is_valid_topic( string $topic_key ): bool {
        if ( self::GENERAL_TOPIC === $topic_key || self::LEGACY_GENERAL_TOPIC === $topic_key ) {
            return true;
        }
        return array_key_exists( $topic_key, self::category_topics() );
    }

    /**
     * Maps a category/topic key to the exact Android NotificationChannel ID.
     */
    public static function resolve_android_channel( string $topic_key ): string {
        $categories = self::category_topics();
        if ( isset( $categories[ $topic_key ]['channel'] ) ) {
            return (string) $categories[ $topic_key ]['channel'];
        }
        return 'netoday_job_alerts';
    }

    /**
     * Automatically detects the best NEToday category topic for a WordPress post
     * by inspecting its WordPress categories, tags, and title.
     */
    public static function detect_category_for_post( WP_Post $post, string $fallback = 'all_india_govt_jobs' ): string {
        $haystack_tokens = array();

        $wp_categories = get_the_category( $post->ID );
        if ( is_array( $wp_categories ) ) {
            foreach ( $wp_categories as $cat ) {
                $haystack_tokens[] = strtolower( (string) $cat->slug );
                $haystack_tokens[] = strtolower( (string) $cat->name );
            }
        }

        $wp_tags = get_the_tags( $post->ID );
        if ( is_array( $wp_tags ) ) {
            foreach ( $wp_tags as $tag ) {
                $haystack_tokens[] = strtolower( (string) $tag->slug );
                $haystack_tokens[] = strtolower( (string) $tag->name );
            }
        }

        $title_lower = strtolower( wp_strip_all_tags( (string) $post->post_title ) );
        $joined_tax  = implode( ' ', $haystack_tokens );

        // Priority 1: Check exam/education-specific categories first so a "Tripura Admit Card" routes to admit_cards
        $priority_order = array(
            'admit_cards',
            'results',
            'answer_keys',
            'scholarships',
            'banking_jobs',
            'ssc_upsc',
            'tripura_govt_jobs',
            'northeast_govt_jobs',
            'education_updates',
            'all_india_govt_jobs',
        );

        $categories = self::category_topics();

        // First pass: match WordPress categories & tags
        foreach ( $priority_order as $topic_key ) {
            $keywords = $categories[ $topic_key ]['keywords'];
            foreach ( $keywords as $kw ) {
                if ( '' !== $joined_tax && false !== strpos( $joined_tax, $kw ) ) {
                    return $topic_key;
                }
            }
        }

        // Second pass: match article title
        foreach ( $priority_order as $topic_key ) {
            $keywords = $categories[ $topic_key ]['keywords'];
            foreach ( $keywords as $kw ) {
                $kw_space = str_replace( '-', ' ', $kw );
                if ( false !== strpos( $title_lower, $kw_space ) ) {
                    return $topic_key;
                }
            }
        }

        return array_key_exists( $fallback, $categories ) ? $fallback : 'all_india_govt_jobs';
    }
}
