package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ads.AdMobConfig
import com.example.ads.AdSlotManager
import com.example.domain.parser.HtmlArticleParser
import com.example.utils.DateUtils
import com.example.utils.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("NEToday", appName)
    }

    @Test
    fun `html parser extracts structured job sections and safe links`() {
        val sampleHtml = """
            <h2>Important Dates</h2>
            <ul>
                <li>Starting Date: 01 Dec 2026</li>
                <li>Last Date: 20 Dec 2026</li>
            </ul>
            <h2>Vacancy Details</h2>
            <table>
                <tr><th>Post Name</th><th>Vacancies</th></tr>
                <tr><td>Junior Engineer</td><td>45 Posts</td></tr>
            </table>
            <h2>Application Fee</h2>
            <p>General: Rs. 200, SC/ST: Rs. 150</p>
            <p><a href="https://tpsc.tripura.gov.in/apply">Apply Online Here</a></p>
            <p><a href="https://tpsc.tripura.gov.in/advt.pdf">Download Official Notification</a></p>
            <p><a href="javascript:alert(1)">Unsafe Link</a></p>
        """.trimIndent()

        val parsed = HtmlArticleParser.parseJobArticle(sampleHtml)
        assertTrue(parsed.hasStructuredHighlights)
        assertEquals(2, parsed.importantDates.size)
        assertTrue(parsed.vacancyDetails.any { it.contains("Junior Engineer") })
        assertTrue(parsed.applicationFee.any { it.contains("Rs. 200") })
        assertEquals("https://tpsc.tripura.gov.in/apply", parsed.applyOnlineUrl)
        assertEquals("https://tpsc.tripura.gov.in/advt.pdf", parsed.officialNotificationUrl)
    }

    @Test
    fun `url validator blocks unsafe schemes and allows https`() {
        assertTrue(UrlValidator.isSafeExternalUrl("https://netoday.in/jobs/"))
        assertFalse(UrlValidator.isSafeExternalUrl("javascript:alert(1)"))
        assertFalse(UrlValidator.isSafeExternalUrl("file:///etc/passwd"))
        assertFalse(UrlValidator.isSafeExternalUrl(""))
    }

    @Test
    fun `date utils formats WordPress ISO dates cleanly`() {
        assertEquals("21 Nov 2026", DateUtils.formatEditorialDate("2026-11-21T09:30:00"))
    }

    @Test
    fun `ad slot manager stays inactive without production IDs`() {
        val manager = AdSlotManager(AdMobConfig())
        assertFalse(manager.shouldShowInterstitialOnArticleOpen())
    }
}
