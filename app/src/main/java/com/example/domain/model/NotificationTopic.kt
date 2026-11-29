package com.example.domain.model

import java.util.Locale

/**
 * Canonical Firebase Cloud Messaging (FCM) topic registry for NEToday Android.
 * Topic keys match the WordPress "NEToday App Manager" plugin 1:1.
 *
 * - [NETODAY_ALL] is the default general public topic so every user receives public updates
 *   without signing in.
 * - The 10 category-specific topics allow optional granular subscriptions.
 */
enum class NotificationTopic(
    val topicKey: String,
    val title: String,
    val description: String,
    val isGeneralDefault: Boolean = false
) {
    NETODAY_ALL(
        topicKey = "netoday-all-updates",
        title = "NEToday All Updates (General)",
        description = "Default public feed for breaking job, exam & education alerts",
        isGeneralDefault = true
    ),
    TRIPURA_GOVT_JOBS(
        topicKey = "tripura_govt_jobs",
        title = "Tripura Government Jobs",
        description = "TPSC, TRBT, Tripura Police & state department recruitments"
    ),
    NORTHEAST_GOVT_JOBS(
        topicKey = "northeast_govt_jobs",
        title = "Northeast Government Jobs",
        description = "Assam, Meghalaya, Manipur, Mizoram, Nagaland & NE state openings"
    ),
    ALL_INDIA_GOVT_JOBS(
        topicKey = "all_india_govt_jobs",
        title = "All India Government Jobs",
        description = "Central government, Railway, Defence & PSU vacancies"
    ),
    BANKING_JOBS(
        topicKey = "banking_jobs",
        title = "Banking Jobs",
        description = "IBPS, SBI, RBI, NABARD & Gramin Bank notifications"
    ),
    SSC_UPSC(
        topicKey = "ssc_upsc",
        title = "SSC and UPSC",
        description = "SSC CGL/CHSL/GD, UPSC CSE, NDA, CDS & central commission exams"
    ),
    ADMIT_CARDS(
        topicKey = "admit_cards",
        title = "Admit Cards",
        description = "Hall ticket downloads, call letters & exam city intimations"
    ),
    RESULTS(
        topicKey = "results",
        title = "Results",
        description = "Merit lists, cut-off marks & final selection results"
    ),
    ANSWER_KEYS(
        topicKey = "answer_keys",
        title = "Answer Keys",
        description = "Official provisional & final exam answer key releases"
    ),
    SCHOLARSHIPS(
        topicKey = "scholarships",
        title = "Scholarships",
        description = "NSP, Tripura & Northeast student scholarship notices"
    ),
    EDUCATION_UPDATES(
        topicKey = "education_updates",
        title = "Education Updates",
        description = "Admissions, board exams, syllabi & career announcements"
    );

    companion object {
        const val GENERAL_TOPIC_KEY = "netoday-all-updates"
        const val LEGACY_GENERAL_TOPIC_KEY = "netoday_all"

        val allTopicKeys: Set<String> = entries.map { it.topicKey }.toSet()

        /**
         * Default public topics subscribed automatically on first install (no sign-in required).
         */
        val defaultTopicKeys: Set<String> = setOf(
            NETODAY_ALL.topicKey,
            TRIPURA_GOVT_JOBS.topicKey,
            NORTHEAST_GOVT_JOBS.topicKey,
            ALL_INDIA_GOVT_JOBS.topicKey,
            ADMIT_CARDS.topicKey,
            RESULTS.topicKey
        )

        private val legacyTopicMapping: Map<String, String> = mapOf(
            LEGACY_GENERAL_TOPIC_KEY to NETODAY_ALL.topicKey,
            "new_govt_jobs" to ALL_INDIA_GOVT_JOBS.topicKey,
            "tripura_jobs" to TRIPURA_GOVT_JOBS.topicKey,
            "exam_results" to RESULTS.topicKey,
            "important_announcements" to EDUCATION_UPDATES.topicKey
        )

        /**
         * Migrates any previously stored legacy topic keys to the current canonical keys
         * and preserves only valid FCM topic names.
         */
        fun normalizeTopics(rawKeys: Set<String>): Set<String> {
            val migrated = mutableSetOf<String>()
            var hadLegacyKey = false
            for (raw in rawKeys) {
                val key = raw.trim().lowercase(Locale.ENGLISH)
                val mapped = legacyTopicMapping[key]
                if (mapped != null) {
                    hadLegacyKey = true
                    migrated.add(mapped)
                } else if (key in allTopicKeys) {
                    migrated.add(key)
                }
            }
            if (hadLegacyKey) {
                migrated.add(NETODAY_ALL.topicKey)
            }
            return migrated
        }

        fun findByKey(rawKey: String?): NotificationTopic? {
            if (rawKey.isNullOrBlank()) return null
            val normalized = rawKey.trim().lowercase(Locale.ENGLISH)
            val canonical = legacyTopicMapping[normalized] ?: normalized
            return entries.firstOrNull { it.topicKey == canonical }
        }
    }
}
