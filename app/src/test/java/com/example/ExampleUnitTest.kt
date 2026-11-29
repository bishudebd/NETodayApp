package com.example

import com.example.ads.AdMobConfig
import com.example.ads.AdSlotManager
import com.example.data.local.CachedArticleDao
import com.example.data.local.CachedArticleEntity
import com.example.data.local.CachedCategoryDao
import com.example.data.local.CachedCategoryEntity
import com.example.data.local.NotificationHistoryDao
import com.example.data.local.NotificationHistoryEntity
import com.example.data.local.RecentSearchDao
import com.example.data.local.RecentSearchEntity
import com.example.data.repository.ArticleRepository
import com.example.data.repository.DeviceRegistrationRepository
import com.example.data.repository.DeviceRegistrationStore
import com.example.data.repository.NotificationHistoryRepository
import com.example.domain.model.ArticleContentBlock
import com.example.domain.model.DeviceRegistrationState
import com.example.domain.model.NetodayCatalog
import com.example.domain.model.NotificationTopic
import com.example.domain.model.RegionFilter
import com.example.domain.model.UserSettings
import com.example.domain.parser.HtmlArticleParser
import com.example.network.DeviceRegistrationApiService
import com.example.network.DeviceRegistrationRequest
import com.example.network.DeviceRegistrationResponse
import com.example.network.WordPressApiService
import com.example.network.WpCategoryDto
import com.example.network.WpFeaturedMediaDto
import com.example.network.WpPostDto
import com.example.network.WpRenderedText
import com.example.network.WpTagDto
import com.example.notifications.DeepLinkParser
import com.example.notifications.NetodayDeepLink
import com.example.notifications.NotificationHelper
import com.example.utils.DateUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class ExampleUnitTest {

    @Test
    fun dateUtilsFormatsWordPressIsoDate() {
        assertEquals("21 Nov 2026", DateUtils.formatEditorialDate("2026-11-21T09:30:00"))
        assertEquals("Recent", DateUtils.formatEditorialDate(""))
    }

    @Test
    fun catalogContainsAllRequiredJobAndEducationCategories() {
        assertEquals(11, NetodayCatalog.jobCategories.size)
        assertEquals(8, NetodayCatalog.educationCategories.size)
        assertNotNull(NetodayCatalog.findByKey("tripura-govt-jobs"))
        assertNotNull(NetodayCatalog.findByKey("northeast-govt-jobs"))
        assertNotNull(NetodayCatalog.findByKey("admit-cards"))
        assertNotNull(NetodayCatalog.findByKey("previous-year-papers"))
    }

    @Test
    fun defaultHomeLayoutStyleIsBentoHub() {
        val defaults = UserSettings()
        assertEquals(com.example.domain.model.HomeLayoutStyle.BENTO, defaults.homeLayoutStyle)
        assertFalse(defaults.notificationsEnabled)
        assertEquals(com.example.domain.model.HomeLayoutStyle.BENTO, com.example.domain.model.HomeLayoutStyle.fromKey(null))
        assertEquals(com.example.domain.model.HomeLayoutStyle.BENTO, com.example.domain.model.HomeLayoutStyle.fromKey("unknown"))
    }

    @Test
    fun notificationTopicsCoverGeneralFeedAndAllTenCategoriesWithMigration() {
        assertEquals(11, NotificationTopic.entries.size)
        assertEquals("netoday-all-updates", NotificationTopic.NETODAY_ALL.topicKey)
        assertEquals("netoday-all-updates", NotificationTopic.GENERAL_TOPIC_KEY)
        assertTrue(NotificationTopic.NETODAY_ALL.topicKey in NotificationTopic.defaultTopicKeys)
        assertTrue(NotificationTopic.TRIPURA_GOVT_JOBS.topicKey in NotificationTopic.defaultTopicKeys)
        assertTrue(NotificationTopic.NORTHEAST_GOVT_JOBS.topicKey in NotificationTopic.defaultTopicKeys)
        assertTrue(NotificationTopic.ALL_INDIA_GOVT_JOBS.topicKey in NotificationTopic.defaultTopicKeys)
        assertTrue(NotificationTopic.ADMIT_CARDS.topicKey in NotificationTopic.defaultTopicKeys)
        assertTrue(NotificationTopic.RESULTS.topicKey in NotificationTopic.defaultTopicKeys)

        val migrated = NotificationTopic.normalizeTopics(
            setOf("netoday_all", "new_govt_jobs", "tripura_jobs", "exam_results", "important_announcements")
        )
        assertTrue("netoday-all-updates" in migrated)
        assertFalse("netoday_all" in migrated)
        assertTrue(NotificationTopic.ALL_INDIA_GOVT_JOBS.topicKey in migrated)
        assertTrue(NotificationTopic.TRIPURA_GOVT_JOBS.topicKey in migrated)
        assertTrue(NotificationTopic.RESULTS.topicKey in migrated)
        assertTrue(NotificationTopic.EDUCATION_UPDATES.topicKey in migrated)
    }

    @Test
    fun adSlotManagerEnforcesProductionConfigAndFrequencyCap() {
        val unconfigured = AdSlotManager(AdMobConfig())
        assertFalse(unconfigured.shouldShowInterstitialOnArticleOpen())

        val configured = AdSlotManager(
            AdMobConfig(
                interstitialUnitId = "ca-app-pub-1234567890123456/1234567890",
                interstitialMinIntervalMillis = 60_000L,
                interstitialArticleClickInterval = 2
            )
        )
        assertFalse(configured.shouldShowInterstitialOnArticleOpen(nowMillis = 100_000L))
        assertTrue(configured.shouldShowInterstitialOnArticleOpen(nowMillis = 101_000L))
        assertFalse(configured.shouldShowInterstitialOnArticleOpen(nowMillis = 110_000L))
        assertFalse(configured.shouldShowInterstitialOnArticleOpen(nowMillis = 120_000L))
        assertFalse(configured.shouldShowInterstitialOnArticleOpen(nowMillis = 200_000L))
        assertTrue(configured.shouldShowInterstitialOnArticleOpen(nowMillis = 201_000L))
    }

    @Test
    fun htmlArticleParserExtractsTableLinksImagesQuotesAndHighlights() {
        val html = """
            <h2>Important Dates</h2>
            <ul><li>Last Date to Apply: 30 Dec 2026</li></ul>
            <figure><img data-lazy-src="https://netoday.in/wp-content/uploads/tpsc-banner.jpg" src="data:image/gif;base64,R0lGODlhAQABAAAAACw="/><figcaption>TPSC Combined Notice</figcaption></figure>
            <blockquote>Candidates must apply online before 5:00 PM at <a href="https://tpsc.tripura.gov.in/">TPSC Portal</a>.</blockquote>
            <table>
                <tr><th>Apply Online</th><td><a href="https://tpsc.tripura.gov.in/apply">Click Here</a></td></tr>
                <tr><th>Official Notification</th><td><a href="https://tpsc.tripura.gov.in/advt.pdf">Download PDF</a></td></tr>
                <tr><th>Official Website</th><td><a href="https://tpsc.tripura.gov.in/">Visit Site</a></td></tr>
            </table>
        """.trimIndent()

        val parsed = HtmlArticleParser.parseJobArticle(html)
        assertEquals("https://netoday.in/wp-content/uploads/tpsc-banner.jpg", HtmlArticleParser.firstImageUrl(html))
        assertEquals("https://tpsc.tripura.gov.in/apply", parsed.applyOnlineUrl)
        assertEquals("https://tpsc.tripura.gov.in/advt.pdf", parsed.officialNotificationUrl)
        assertEquals("https://tpsc.tripura.gov.in/", parsed.officialWebsiteUrl)
        assertTrue(parsed.importantDates.any { "30 Dec 2026" in it })

        val table = parsed.contentBlocks.filterIsInstance<ArticleContentBlock.KeyValueTable>().first()
        assertEquals("https://tpsc.tripura.gov.in/apply", table.rows[0].actionUrl)
        assertEquals("https://tpsc.tripura.gov.in/advt.pdf", table.rows[1].actionUrl)

        val imageBlock = parsed.contentBlocks.filterIsInstance<ArticleContentBlock.InlineImage>().first()
        assertEquals("https://netoday.in/wp-content/uploads/tpsc-banner.jpg", imageBlock.imageUrl)
        assertEquals("TPSC Combined Notice", imageBlock.caption)

        val quoteBlock = parsed.contentBlocks.filterIsInstance<ArticleContentBlock.CalloutQuote>().first()
        assertTrue("5:00 PM" in quoteBlock.text)
        assertEquals(1, quoteBlock.links.size)
        assertEquals("https://tpsc.tripura.gov.in/", quoteBlock.links.first().url)
    }

    @Test
    fun htmlArticleParserPreservesInlineLinksOrderedListsDataTablesAgeLimitAndNeverFabricates() {
        val recruitmentHtml = """
            <p>Check the <a href="https://ssc.gov.in/portal">SSC Official Portal</a> or read <a href="javascript:alert(1)">unsafe script</a> safely.</p>
            <script>window.evil = true;</script>
            <h2>Eligibility Criteria</h2>
            <ul>
                <li><strong>Qualification:</strong> Bachelor&#8217;s Degree from a recognized university.</li>
                <li><strong>Age Limit:</strong> 18 to 32 years (relaxation as per Govt rules).</li>
            </ul>
            <h2>Vacancy Details</h2>
            <table>
                <tr><th>Post Name</th><th>Vacancies</th><th>Pay Level</th><th>Notice</th></tr>
                <tr><td>Junior Clerk</td><td>45</td><td>Level 4</td><td><a href="https://ssc.gov.in/clerk.pdf">PDF</a></td></tr>
                <tr><td>Technical Assistant</td><td>12</td><td>Level 6</td><td><a href="https://ssc.gov.in/tech.pdf">PDF</a></td></tr>
            </table>
            <h2>How to Apply</h2>
            <ol>
                <li>Visit <a href="https://ssc.gov.in/apply">SSC Registration</a>.</li>
                <li>Upload photograph and submit before deadline.</li>
            </ol>
            <p>Join our <a href="https://t.me/netoday_channel">Telegram Apply Alerts</a> or <a href="https://netoday.in/tripura-jobs/">Apply More Jobs</a>.</p>
        """.trimIndent()

        val parsed = HtmlArticleParser.parseJobArticle(recruitmentHtml)

        // Inline link preserved; javascript: stripped safely while text remains
        val introPara = parsed.contentBlocks.filterIsInstance<ArticleContentBlock.Paragraph>().first()
        assertEquals(1, introPara.links.size)
        assertEquals("https://ssc.gov.in/portal", introPara.links.first().url)
        assertEquals(
            "SSC Official Portal",
            introPara.text.substring(introPara.links.first().start, introPara.links.first().end)
        )
        assertTrue("unsafe script" in introPara.text)
        assertFalse("window.evil" in introPara.text)

        // Dedicated Age Limit separated from Qualification/Eligibility
        assertTrue(parsed.eligibility.any { "Bachelor" in it })
        assertTrue(parsed.eligibility.none { "18 to 32" in it })
        assertTrue(parsed.ageLimit.any { "18 to 32" in it })

        // Ordered vs unordered list preservation + inline link inside ordered list
        val lists = parsed.contentBlocks.filterIsInstance<ArticleContentBlock.BulletList>()
        assertEquals(2, lists.size)
        assertFalse(lists[0].isOrdered)
        assertTrue(lists[1].isOrdered)
        assertEquals("https://ssc.gov.in/apply", lists[1].items.first().links.first().url)

        // Multi-column DataTable preserved (3+ columns) with cell links
        val dataTable = parsed.contentBlocks.filterIsInstance<ArticleContentBlock.DataTable>().first()
        assertEquals(listOf("Post Name", "Vacancies", "Pay Level", "Notice"), dataTable.headers)
        assertEquals(2, dataTable.rows.size)
        assertEquals("https://ssc.gov.in/clerk.pdf", dataTable.rows[0][3].actionUrl)
        assertTrue(parsed.vacancyDetails.any { "Junior Clerk" in it })

        // External apply link ignores Telegram and internal netoday.in links
        assertEquals("https://ssc.gov.in/apply", parsed.applyOnlineUrl)
        assertEquals("https://ssc.gov.in/clerk.pdf", parsed.officialNotificationUrl)

        // Zero fabrication test: plain editorial news article must not fabricate job fields or apply links
        val plainNewsHtml = "<p>Tripura schools announce winter vacation calendar for all districts.</p>"
        val plainParsed = HtmlArticleParser.parseJobArticle(plainNewsHtml)
        assertFalse(plainParsed.hasStructuredHighlights)
        assertTrue(plainParsed.importantDates.isEmpty())
        assertTrue(plainParsed.vacancyDetails.isEmpty())
        assertTrue(plainParsed.eligibility.isEmpty())
        assertTrue(plainParsed.ageLimit.isEmpty())
        assertTrue(plainParsed.applicationFee.isEmpty())
        assertTrue(plainParsed.selectionProcess.isEmpty())
        assertTrue(plainParsed.howToApply.isEmpty())
        assertNull(plainParsed.applyOnlineUrl)
        assertNull(plainParsed.officialNotificationUrl)
        assertNull(plainParsed.officialWebsiteUrl)
    }

    @Test
    fun wordPressRepositoryHandlesPaginationMediaFallbackNewPostsAndOfflineCache() = runTest {
        val fakeApi = FakeWordPressApiService()
        val fakeArticleDao = FakeCachedArticleDao()
        val fakeCategoryDao = FakeCachedCategoryDao()
        val fakeSearchDao = FakeRecentSearchDao()

        val repo = ArticleRepository(
            api = fakeApi,
            articleDao = fakeArticleDao,
            categoryDao = fakeCategoryDao,
            recentSearchDao = fakeSearchDao
        )

        // 1. Live category & tag sync maps WordPress taxonomy IDs & persists categories to Room cache
        val resolvedCategories = repo.getResolvedCategories(forceRefresh = true)
        val tripura = resolvedCategories.first { it.key == "tripura-govt-jobs" }
        assertEquals(42, tripura.resolvedWpId)
        assertTrue(217 in tripura.resolvedWpTagIds)
        assertEquals(128, tripura.postCount)
        assertTrue(fakeCategoryDao.getCategoriesSnapshot().isNotEmpty())

        // 1b. Regional filtering dynamically passes resolved Tripura tag IDs
        val tripuraFeed = repo.fetchLatestPosts(page = 1, perPage = 10, regionFilter = RegionFilter.TRIPURA).getOrThrow()
        assertTrue(tripuraFeed.articles.isNotEmpty())
        assertEquals("217", fakeApi.lastTagIds)

        // 2. Live posts fetch resolves media fallback via /wp/v2/media/{id} & reads pagination headers
        val page1 = repo.fetchLatestPosts(page = 1, perPage = 10, forceRefresh = true).getOrThrow()
        assertEquals(2, page1.articles.size)
        assertEquals(2, page1.totalPages)
        assertEquals(14, page1.totalItems)
        assertTrue(page1.hasMore)
        assertEquals(
            "https://netoday.in/wp-content/uploads/media-900.jpg",
            page1.articles.first().featuredImageUrl
        )
        assertEquals(WordPressApiService.CACHE_CONTROL_NO_CACHE, fakeApi.lastCacheControl)

        // 3. Newly published WordPress article is automatically detected via checkForNewPosts
        fakeApi.postsPage1 = listOf(
            WpPostDto(
                id = 5003L,
                date = "2026-11-21T21:30:00",
                link = "https://netoday.in/new-trbt-recruitment/",
                title = WpRenderedText("TRBT Graduate Teacher Recruitment 2026"),
                excerpt = WpRenderedText("<p>Fresh notification released.</p>"),
                content = WpRenderedText("<p>Apply online now.</p>"),
                categories = listOf(42)
            )
        ) + fakeApi.postsPage1

        val delta = repo.checkForNewPosts(knownTopIds = setOf(5001L, 5002L)).getOrThrow()
        assertEquals(1, delta.newArticles.size)
        assertEquals(5003L, delta.newArticles.first().id)

        // 4. WordPress HTTP 400 rest_post_invalid_page_number gracefully terminates pagination
        val pastEnd = repo.fetchLatestPosts(page = 99, perPage = 10).getOrThrow()
        assertTrue(pastEnd.articles.isEmpty())
        assertFalse(pastEnd.hasMore)

        // 5. Network failure transparently falls back to cached Room articles
        fakeApi.throwNetworkError = true
        val offlinePage = repo.fetchLatestPosts(page = 1, perPage = 10).getOrThrow()
        assertTrue(offlinePage.isFromCache)
        assertTrue(offlinePage.articles.any { it.id == 5003L })
    }

    @Test
    fun deepLinkParserEnforcesTrustedNetodayHttpsDomainAllowlist() {
        assertEquals(
            "https://netoday.in/tpsc-recruitment-2026/",
            DeepLinkParser.sanitizeTrustedNetodayUrl("https://netoday.in/tpsc-recruitment-2026/")
        )
        assertEquals(
            "https://www.netoday.in/?p=456",
            DeepLinkParser.sanitizeTrustedNetodayUrl("https://www.netoday.in/?p=456")
        )
        // Reject insecure HTTP, phishing subdomains, foreign domains, and non-web schemes
        assertNull(DeepLinkParser.sanitizeTrustedNetodayUrl("http://netoday.in/tpsc-recruitment/"))
        assertNull(DeepLinkParser.sanitizeTrustedNetodayUrl("https://evil.com/netoday.in/post"))
        assertNull(DeepLinkParser.sanitizeTrustedNetodayUrl("https://netoday.in.evil.com/post"))
        assertNull(DeepLinkParser.sanitizeTrustedNetodayUrl("javascript:alert(1)"))
        assertNull(DeepLinkParser.sanitizeTrustedNetodayUrl(""))
    }

    @Test
    fun deepLinkParserHandlesForegroundBackgroundFcmPayloadsAndWordPressUrls() {
        // Background FCM numeric article_id / post_id
        assertEquals(
            NetodayDeepLink.ArticleById(9876L),
            DeepLinkParser.parseFromMap(mapOf("article_id" to "9876"))
        )
        assertEquals(
            NetodayDeepLink.ArticleById(5432L),
            DeepLinkParser.parseFromMap(mapOf("post_id" to "5432"))
        )
        // WordPress numeric query permalink (?p=...)
        assertEquals(
            NetodayDeepLink.ArticleById(12345L),
            DeepLinkParser.parseFromUrl("https://netoday.in/?p=12345")
        )
        // Category permalink and direct FCM category_key
        assertEquals(
            NetodayDeepLink.CategoryByKey("tripura-govt-jobs"),
            DeepLinkParser.parseFromUrl("https://netoday.in/category/tripura-govt-jobs/")
        )
        assertEquals(
            NetodayDeepLink.CategoryByKey("admit-cards"),
            DeepLinkParser.parseFromMap(mapOf("category_key" to "admit-card"))
        )
        // Standard article slug URL
        assertEquals(
            NetodayDeepLink.ArticleByUrl("https://netoday.in/sbi-po-notification-2026/"),
            DeepLinkParser.parseFromMap(mapOf("article_url" to "https://netoday.in/sbi-po-notification-2026/"))
        )
        // Untrusted URL in FCM data must be dropped safely
        assertEquals(
            NetodayDeepLink.None,
            DeepLinkParser.parseFromMap(mapOf("url" to "https://phishing.example.com/fake-job"))
        )
    }

    @Test
    fun notificationHelperRoutesTopicsToDedicatedAndroidChannelsAndBuildsDedupKeys() {
        assertEquals(NotificationHelper.CHANNEL_JOBS, NotificationHelper.resolveChannelId(NotificationTopic.NETODAY_ALL.topicKey))
        assertEquals(NotificationHelper.CHANNEL_JOBS, NotificationHelper.resolveChannelId(NotificationTopic.TRIPURA_GOVT_JOBS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_JOBS, NotificationHelper.resolveChannelId(NotificationTopic.NORTHEAST_GOVT_JOBS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_JOBS, NotificationHelper.resolveChannelId(NotificationTopic.ALL_INDIA_GOVT_JOBS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_JOBS, NotificationHelper.resolveChannelId(NotificationTopic.BANKING_JOBS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_JOBS, NotificationHelper.resolveChannelId(NotificationTopic.SSC_UPSC.topicKey))
        assertEquals(NotificationHelper.CHANNEL_EXAMS, NotificationHelper.resolveChannelId(NotificationTopic.ADMIT_CARDS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_EXAMS, NotificationHelper.resolveChannelId(NotificationTopic.RESULTS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_EXAMS, NotificationHelper.resolveChannelId(NotificationTopic.ANSWER_KEYS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_ANNOUNCEMENTS, NotificationHelper.resolveChannelId(NotificationTopic.SCHOLARSHIPS.topicKey))
        assertEquals(NotificationHelper.CHANNEL_ANNOUNCEMENTS, NotificationHelper.resolveChannelId(NotificationTopic.EDUCATION_UPDATES.topicKey))

        assertEquals(
            "evt_wp_5001_new_post_abc",
            NotificationHelper.buildDeduplicationKey(
                eventId = "wp_5001_new_post_abc",
                postId = 5001L,
                notificationType = "new_post",
                timestamp = "1732690000",
                messageId = "fcm_999"
            )
        )
        assertEquals(
            "post_5001_post_update_1732690000",
            NotificationHelper.buildDeduplicationKey(
                eventId = null,
                postId = 5001L,
                notificationType = "post_update",
                timestamp = "1732690000",
                messageId = "fcm_999"
            )
        )
    }

    @Test
    fun notificationHistoryRepositoryRecordsDeduplicatesTracksReadAndSanitizesUrls() = runTest {
        val fakeDao = FakeNotificationHistoryDao()
        val repo = NotificationHistoryRepository(fakeDao)

        // Record initial notification with trusted URL
        val id1 = repo.recordNotification(
            messageId = "fcm_msg_001",
            title = "TPSC Combined Recruitment 2026",
            body = "Applications open for Tripura govt posts.",
            topicKey = NotificationTopic.TRIPURA_GOVT_JOBS.topicKey,
            articleId = 5001L,
            articleUrl = "https://netoday.in/tpsc-combined/",
            categoryKey = "tripura-govt-jobs",
            receivedAtMillis = 1_700_000_000_000L
        )
        assertEquals("fcm_msg_001", id1)
        assertTrue(repo.hasNotification("fcm_msg_001"))
        assertEquals(1, repo.observeUnreadCount().first())

        // Duplicate delivery with same messageId must deduplicate and preserve read state when marked read
        repo.recordNotification(
            messageId = "fcm_msg_001",
            title = "TPSC Combined Recruitment 2026",
            body = "Applications open for Tripura govt posts.",
            topicKey = NotificationTopic.TRIPURA_GOVT_JOBS.topicKey,
            articleId = 5001L,
            articleUrl = "https://netoday.in/tpsc-combined/",
            categoryKey = "tripura-govt-jobs",
            receivedAtMillis = 1_700_000_005_000L,
            markAsRead = true
        )
        val afterDedupe = repo.observeHistory().first()
        assertEquals(1, afterDedupe.size)
        assertTrue(afterDedupe.first().isRead)
        assertEquals(0, repo.observeUnreadCount().first())

        // Untrusted phishing URL must be dropped while notification is still recorded safely
        val id2 = repo.recordNotification(
            messageId = "fcm_msg_002",
            title = "Important Exam Notice",
            body = "Check updated syllabus.",
            topicKey = NotificationTopic.EDUCATION_UPDATES.topicKey,
            articleId = null,
            articleUrl = "https://evil.example.com/phish",
            categoryKey = null,
            receivedAtMillis = 1_700_000_010_000L
        )
        assertEquals(1, repo.observeUnreadCount().first())
        val savedSecond = repo.observeHistory().first().first { it.id == id2 }
        assertNull(savedSecond.articleUrl)

        // markAllAsRead and clearAllHistory
        repo.markAllAsRead()
        assertEquals(0, repo.observeUnreadCount().first())

        repo.deleteNotification(id1)
        assertEquals(1, repo.observeHistory().first().size)

        repo.clearAllHistory()
        assertTrue(repo.observeHistory().first().isEmpty())
    }

    @Test
    fun articleRepositoryResolvesArticleIdFromOfflineCacheByUrlOrSlug() = runTest {
        val fakeApi = FakeWordPressApiService()
        val fakeArticleDao = FakeCachedArticleDao()
        val repo = ArticleRepository(
            api = fakeApi,
            articleDao = fakeArticleDao,
            categoryDao = FakeCachedCategoryDao(),
            recentSearchDao = FakeRecentSearchDao()
        )

        // Populate Room cache while online
        repo.fetchLatestPosts(page = 1, perPage = 10, forceRefresh = true).getOrThrow()

        // Switch offline and verify notification/deep-link URL resolves cleanly from Room cache
        fakeApi.throwNetworkError = true
        val resolvedByExactUrl = repo.resolveArticleIdFromUrl("https://netoday.in/tpsc-combined/")
        assertEquals(5001L, resolvedByExactUrl)

        val resolvedBySlugWithoutTrailingSlash = repo.resolveArticleIdFromUrl("https://netoday.in/sbi-po-admit-card")
        assertEquals(5002L, resolvedBySlugWithoutTrailingSlash)

        // Untrusted foreign URL still returns null
        assertNull(repo.resolveArticleIdFromUrl("https://evil.com/tpsc-combined/"))
    }

    @Test
    fun deviceRegistrationRepositoryHandlesRealTokenSyncDeduplicationRotationAndOfflineRetry() = runTest {
        val fakeApi = FakeDeviceRegistrationApiService()
        val fakeStore = FakeDeviceRegistrationStore()
        var currentToken: String? =
            "cRealFcmTokenAlpha1234567890:APA91bG9qX8vL2mN4pR6tV8wY0zA1bC2dE3fG4hI5jK6lM7nO8pQ9rS0tU1vW2xY3z"
        var topicSyncCalls = 0
        var lastSyncedTopics: Set<String> = emptySet()
        var clockMillis = 1_764_220_800_000L

        val repo = DeviceRegistrationRepository(
            api = fakeApi,
            store = fakeStore,
            enableFcmAutoInit = {},
            fetchTokenProvider = { currentToken },
            topicSyncProvider = { _, topics ->
                topicSyncCalls++
                lastSyncedTopics = topics
                true
            },
            nowProvider = { clockMillis }
        )

        // 1. First automatic startup registers real token with WordPress without login & subscribes to netoday-all-updates
        val initial = repo.registerCurrentDevice(appVersion = "1.0.0")
        assertTrue(initial.isFullySynced)
        assertEquals(1, fakeApi.requests.size)
        val firstReq = fakeApi.requests.single()
        assertEquals("device_install_123456", firstReq.deviceId)
        assertEquals(currentToken, firstReq.fcmToken)
        assertNull(firstReq.previousToken)
        assertEquals("android", firstReq.platform)
        assertEquals("1.0.0", firstReq.appVersion)
        assertEquals(clockMillis, firstReq.registeredAtMillis)
        assertTrue("netoday-all-updates" in firstReq.topics)
        assertTrue(NotificationTopic.NETODAY_ALL.topicKey in lastSyncedTopics)

        // 2. Repeat startup with unchanged token/version/topics skips duplicate WordPress POST
        val repeat = repo.registerCurrentDevice(appVersion = "1.0.0")
        assertTrue(repeat.isFullySynced)
        assertEquals(1, fakeApi.requests.size)

        // 3. Firebase onNewToken() rotates token and sends previous_token so WordPress updates in place
        clockMillis += 60_000L
        val rotatedToken =
            "dRealFcmTokenBeta9876543210:APA91bH1kM3pQ5sT7vW9xZ0aB2cD4eF6gH8iJ0kL2mN4oP6qR8sT0uV2wX4yZ6aB8c"
        val rotated = repo.handleNewToken(newToken = rotatedToken, appVersion = "1.0.1")
        assertTrue(rotated.isFullySynced)
        assertEquals(2, fakeApi.requests.size)
        val secondReq = fakeApi.requests.last()
        assertEquals(rotatedToken, secondReq.fcmToken)
        assertEquals(currentToken, secondReq.previousToken)
        assertEquals("1.0.1", secondReq.appVersion)

        // 4. Offline failure queues pendingWordPressSync and retryPendingSyncIfNeeded replays cleanly when online
        currentToken =
            "eRealFcmTokenGamma555555555:APA91bZ9yX7wV5uT3sR1qP9oN7mL5kJ3iH1gF9eD7cB5aZ3yX1wV9uT7sR5qP3oN1m"
        fakeApi.throwNetworkError = true
        val offlineResult = repo.registerCurrentDevice(appVersion = "1.0.1")
        assertTrue(offlineResult.tokenAvailable)
        assertFalse(offlineResult.wordPressSynced)
        assertTrue(fakeStore.deviceRegistrationFlow.first().pendingWordPressSync)

        fakeApi.throwNetworkError = false
        val retried = repo.retryPendingSyncIfNeeded(appVersion = "1.0.1")
        assertTrue(retried.isFullySynced)
        assertFalse(fakeStore.deviceRegistrationFlow.first().pendingWordPressSync)
        assertEquals(3, fakeApi.requests.size)
        assertEquals(currentToken, fakeApi.requests.last().fcmToken)
        assertEquals(rotatedToken, fakeApi.requests.last().previousToken)

        // 5. Missing/blank token never registers a fake token with WordPress
        currentToken = "   "
        val blankResult = repo.registerCurrentDevice(appVersion = "1.0.1")
        assertFalse(blankResult.tokenAvailable)
        assertFalse(blankResult.wordPressSynced)
        assertEquals(3, fakeApi.requests.size)
        assertTrue(topicSyncCalls >= 4)
    }

    private class FakeWordPressApiService : WordPressApiService {
        var throwNetworkError = false
        var lastCacheControl: String? = null
        var lastTagIds: String? = null

        var postsPage1: List<WpPostDto> = listOf(
            WpPostDto(
                id = 5001L,
                date = "2026-11-21T10:00:00",
                link = "https://netoday.in/tpsc-combined/",
                title = WpRenderedText("TPSC Combined Recruitment 2026"),
                excerpt = WpRenderedText("<p>Apply for Tripura state posts.</p>"),
                content = WpRenderedText("<p>Full notification details.</p>"),
                categories = listOf(42),
                tags = listOf(217),
                featuredMediaId = 900L
            ),
            WpPostDto(
                id = 5002L,
                date = "2026-11-20T09:00:00",
                link = "https://netoday.in/sbi-po-admit-card/",
                title = WpRenderedText("SBI PO Admit Card Released"),
                excerpt = WpRenderedText("<p>Download hall ticket.</p>"),
                content = WpRenderedText("<p>Admit card link inside.</p>"),
                categories = listOf(42)
            )
        )

        override suspend fun getPosts(
            page: Int,
            perPage: Int,
            categoryIds: String?,
            tagIds: String?,
            search: String?,
            orderBy: String,
            order: String,
            exclude: String?,
            after: String?,
            status: String,
            embed: Int,
            cacheControl: String?
        ): Response<List<WpPostDto>> {
            lastCacheControl = cacheControl
            lastTagIds = tagIds
            if (throwNetworkError) throw IOException("Offline")
            if (page > 2) {
                val errJson = """{"code":"rest_post_invalid_page_number","message":"The page number requested is larger than the number of pages available."}"""
                return Response.error(400, errJson.toResponseBody("application/json".toMediaType()))
            }
            val headers = Headers.headersOf("X-WP-TotalPages", "2", "X-WP-Total", "14")
            return Response.success(postsPage1, headers)
        }

        override suspend fun getPostById(id: Long, embed: Int, cacheControl: String?): Response<WpPostDto> {
            if (throwNetworkError) throw IOException("Offline")
            val match = postsPage1.firstOrNull { it.id == id }
                ?: return Response.error(404, "{}".toResponseBody("application/json".toMediaType()))
            return Response.success(match)
        }

        override suspend fun getPostBySlug(slug: String, embed: Int, cacheControl: String?): Response<List<WpPostDto>> {
            if (throwNetworkError) throw IOException("Offline")
            return Response.success(postsPage1.take(1))
        }

        override suspend fun getCategories(
            page: Int,
            perPage: Int,
            hideEmpty: Boolean,
            orderBy: String,
            order: String,
            cacheControl: String?
        ): Response<List<WpCategoryDto>> {
            if (throwNetworkError) throw IOException("Offline")
            val cats = listOf(
                WpCategoryDto(id = 42, name = "Tripura Govt Jobs", slug = "tripura-govt-jobs", count = 128)
            )
            return Response.success(cats, Headers.headersOf("X-WP-TotalPages", "1"))
        }

        override suspend fun getTags(
            page: Int,
            perPage: Int,
            hideEmpty: Boolean,
            orderBy: String,
            order: String,
            cacheControl: String?
        ): Response<List<WpTagDto>> {
            if (throwNetworkError) throw IOException("Offline")
            val tags = listOf(
                WpTagDto(id = 217, name = "Employment Tripura", slug = "employment-tripura", count = 150)
            )
            return Response.success(tags, Headers.headersOf("X-WP-TotalPages", "1"))
        }

        override suspend fun getMediaById(mediaId: Long): Response<WpFeaturedMediaDto> {
            if (throwNetworkError) throw IOException("Offline")
            return Response.success(
                WpFeaturedMediaDto(
                    id = mediaId,
                    sourceUrl = "https://netoday.in/wp-content/uploads/media-$mediaId.jpg"
                )
            )
        }
    }

    private class FakeCachedArticleDao : CachedArticleDao {
        private val store = MutableStateFlow<Map<Long, CachedArticleEntity>>(emptyMap())

        override fun observeRecentArticles(limit: Int): Flow<List<CachedArticleEntity>> =
            store.map { it.values.sortedByDescending { e -> e.publishedDate }.take(limit) }

        override suspend fun getRecentArticles(limit: Int): List<CachedArticleEntity> =
            store.value.values.sortedByDescending { it.publishedDate }.take(limit)

        override fun observeBookmarkedArticles(): Flow<List<CachedArticleEntity>> =
            store.map { it.values.filter { e -> e.bookmarked } }

        override fun observeBookmarkedIds(): Flow<List<Long>> =
            store.map { it.values.filter { e -> e.bookmarked }.map { e -> e.id } }

        override suspend fun getBookmarkedArticlesSnapshot(): List<CachedArticleEntity> =
            store.value.values.filter { it.bookmarked }

        override suspend fun getArticleById(id: Long): CachedArticleEntity? = store.value[id]

        override suspend fun findArticleByLinkOrSlug(exactUrl: String, slugSegment: String): CachedArticleEntity? =
            store.value.values.firstOrNull { entity ->
                entity.link == exactUrl ||
                    entity.link == "$exactUrl/" ||
                    entity.link.contains("/$slugSegment", ignoreCase = true)
            }

        override fun observeArticleById(id: Long): Flow<CachedArticleEntity?> =
            store.map { it[id] }

        override suspend fun searchCachedArticles(query: String): List<CachedArticleEntity> =
            store.value.values.filter { it.title.contains(query, ignoreCase = true) }

        override suspend fun upsertArticle(entity: CachedArticleEntity) {
            store.value = store.value + (entity.id to entity)
        }

        override suspend fun upsertArticles(entities: List<CachedArticleEntity>) {
            store.value = store.value + entities.associateBy { it.id }
        }

        override suspend fun updateBookmarkStatus(id: Long, bookmarked: Boolean, bookmarkedAt: Long) {
            val existing = store.value[id] ?: return
            store.value = store.value + (id to existing.copy(bookmarked = bookmarked, bookmarkedAt = bookmarkedAt))
        }

        override suspend fun pruneOldCache(olderThanMillis: Long) = Unit
    }

    private class FakeNotificationHistoryDao : NotificationHistoryDao {
        private val store = MutableStateFlow<Map<String, NotificationHistoryEntity>>(emptyMap())

        override fun observeHistory(limit: Int): Flow<List<NotificationHistoryEntity>> =
            store.map { it.values.sortedByDescending { e -> e.receivedAtMillis }.take(limit) }

        override fun observeUnreadCount(): Flow<Int> =
            store.map { it.values.count { e -> !e.isRead } }

        override suspend fun getById(id: String): NotificationHistoryEntity? = store.value[id]

        override suspend fun getLatestByArticleId(articleId: Long): NotificationHistoryEntity? =
            store.value.values
                .filter { it.articleId == articleId }
                .maxByOrNull { it.receivedAtMillis }

        override suspend fun upsert(entity: NotificationHistoryEntity) {
            store.value = store.value + (entity.id to entity)
        }

        override suspend fun markAsRead(id: String) {
            val existing = store.value[id] ?: return
            store.value = store.value + (id to existing.copy(isRead = true))
        }

        override suspend fun markAllAsRead() {
            store.value = store.value.mapValues { (_, entity) -> entity.copy(isRead = true) }
        }

        override suspend fun deleteById(id: String) {
            store.value = store.value - id
        }

        override suspend fun clearAll() {
            store.value = emptyMap()
        }

        override suspend fun pruneToLimit(keepLimit: Int) {
            val kept = store.value.values
                .sortedByDescending { it.receivedAtMillis }
                .take(keepLimit)
                .associateBy { it.id }
            store.value = kept
        }
    }

    private class FakeCachedCategoryDao : CachedCategoryDao {
        private val store = MutableStateFlow<List<CachedCategoryEntity>>(emptyList())
        override fun observeCategories(): Flow<List<CachedCategoryEntity>> = store
        override suspend fun getCategoriesSnapshot(): List<CachedCategoryEntity> = store.value
        override suspend fun upsertCategories(entities: List<CachedCategoryEntity>) {
            store.value = entities
        }
        override suspend fun clearAll() {
            store.value = emptyList()
        }
    }

    private class FakeRecentSearchDao : RecentSearchDao {
        private val store = MutableStateFlow<List<RecentSearchEntity>>(emptyList())
        override fun observeRecentSearches(): Flow<List<RecentSearchEntity>> = store
        override suspend fun upsertSearch(entry: RecentSearchEntity) {
            store.value = (listOf(entry) + store.value.filterNot { it.query == entry.query })
        }
        override suspend fun deleteSearch(query: String) {
            store.value = store.value.filterNot { it.query == query }
        }
        override suspend fun clearAll() {
            store.value = emptyList()
        }
    }

    private class FakeDeviceRegistrationApiService : DeviceRegistrationApiService {
        var throwNetworkError = false
        val requests = mutableListOf<DeviceRegistrationRequest>()

        override suspend fun registerDevice(
            request: DeviceRegistrationRequest,
            appId: String,
            cacheControl: String
        ): Response<DeviceRegistrationResponse> {
            if (throwNetworkError) throw IOException("Offline")
            requests += request
            return Response.success(
                DeviceRegistrationResponse(
                    success = true,
                    action = if (requests.size == 1) "created" else "updated",
                    deviceId = request.deviceId,
                    registeredAt = "2026-11-27 12:00:00",
                    updatedAt = "2026-11-27 12:00:00",
                    generalTopic = NotificationTopic.GENERAL_TOPIC_KEY
                )
            )
        }
    }

    private class FakeDeviceRegistrationStore : DeviceRegistrationStore {
        private val settings = MutableStateFlow(UserSettings(notificationsEnabled = true))
        private val registration = MutableStateFlow(
            DeviceRegistrationState(deviceId = "device_install_123456")
        )

        override val settingsFlow: Flow<UserSettings> = settings
        override val deviceRegistrationFlow: Flow<DeviceRegistrationState> = registration

        override suspend fun getOrCreateDeviceId(): String = registration.value.deviceId

        override suspend fun saveFcmToken(token: String, registeredAtMillis: Long) {
            registration.value = registration.value.copy(
                fcmToken = token,
                lastRegisteredAtMillis = registeredAtMillis
            )
        }

        override suspend fun markWordPressDeviceSynced(
            token: String,
            fingerprint: String,
            syncedAtMillis: Long
        ) {
            registration.value = registration.value.copy(
                wordPressSyncedToken = token,
                wordPressSyncedFingerprint = fingerprint,
                wordPressSyncedAtMillis = syncedAtMillis,
                pendingWordPressSync = false
            )
        }

        override suspend fun setPendingWordPressDeviceSync(pending: Boolean) {
            registration.value = registration.value.copy(pendingWordPressSync = pending)
        }

        override suspend fun setPendingTopicSync(pending: Boolean) {
            registration.value = registration.value.copy(pendingTopicSync = pending)
        }
    }
}
