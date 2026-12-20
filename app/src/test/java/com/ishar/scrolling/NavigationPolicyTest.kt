package com.ishar.scrolling

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationPolicyTest {
    @Test
    fun applicationDestinationsAreTikTokForYouAndExplore() {
        assertEquals(listOf(Site.TIKTOK), Site.entries)
        assertEquals("https://www.tiktok.com/", BrowserDestination.TIKTOK_FOR_YOU.url)
        assertEquals(Site.TIKTOK, BrowserDestination.TIKTOK_FOR_YOU.site)
        assertEquals("https://www.tiktok.com/explore", BrowserDestination.TIKTOK_EXPLORE.url)
        assertEquals(Site.TIKTOK, BrowserDestination.TIKTOK_EXPLORE.site)
    }

    @Test
    fun gridVideoLinksAndExplorePagesAreRecognised() {
        assertTrue(NavigationPolicy.isVideoUrl("https://www.tiktok.com/@creator/video/123456"))
        assertTrue(NavigationPolicy.isVideoUrl("https://www.tiktok.com/video/123456"))
        assertTrue(NavigationPolicy.isExploreUrl("https://www.tiktok.com/explore"))
        assertFalse(NavigationPolicy.isVideoUrl("https://www.tiktok.com/explore"))
        assertFalse(NavigationPolicy.isExploreUrl("https://www.tiktok.com/"))
        assertFalse(NavigationPolicy.isVideoUrl("https://www.tiktok.com/@creator"))
        assertFalse(NavigationPolicy.isVideoUrl("https://www.tiktok.com.evil.example/@x/video/1"))
        assertFalse(NavigationPolicy.isExploreUrl("https://www.tiktok.com.evil.example/explore"))
        assertFalse(NavigationPolicy.isVideoUrl(null))
        assertFalse(NavigationPolicy.isExploreUrl(null))
    }

    @Test
    fun specialSchemesAreBlockedInsteadOfLeavingTheWebView() {
        listOf(
            "snssdk1128://aweme/detail/123",
            "intent://www.tiktok.com/@creator/video/123#Intent;scheme=https;end",
            "market://details?id=com.zhiliaoapp.musically",
            "javascript:alert(1)",
            // Plain HTTP can never load: the manifest disables cleartext.
            "http://example.com/video",
            "http://www.tiktok.com/@creator",
        ).forEach { url ->
            assertEquals(
                UrlNavigationDecision.BLOCK_NON_WEB_SCHEME,
                NavigationPolicy.classifyUrl(url),
            )
        }
    }

    @Test
    fun tiktokHttpsPagesStayInTheWebView() {
        listOf(
            "https://www.tiktok.com/@creator",
            "https://tiktok.com/",
            "https://m.tiktok.com/v/123",
            "https://vt.tiktok.com/ZSexample/",
        ).forEach { url ->
            assertEquals(
                UrlNavigationDecision.LOAD_IN_WEBVIEW,
                NavigationPolicy.classifyUrl(url),
            )
        }
    }

    @Test
    fun nonTikTokHttpsHostsAreBlockedForTheMainFrame() {
        listOf(
            "https://support.google.com/store",
            "https://example.com/video",
            // Look-alike hosts must not pass as Google Play or TikTok.
            "https://play.google.com.evil.example/store",
            "https://play.google.com@evil.example/store",
            "https://tiktok.com.evil.example/@creator",
            "https://www.tiktok.com@evil.example/@creator",
            "https://evil-tiktok.com/@creator",
        ).forEach { url ->
            assertEquals(
                UrlNavigationDecision.BLOCK_NON_WEB_SCHEME,
                NavigationPolicy.classifyUrl(url),
            )
        }
    }

    @Test
    fun subframeNavigationsAreNotHostFiltered() {
        // Login and captcha iframes live on other hosts; only the top-level
        // page is held to the TikTok allowlist.
        assertEquals(
            UrlNavigationDecision.LOAD_IN_WEBVIEW,
            NavigationPolicy.classifyUrl("https://accounts.google.com/o/oauth2", isForMainFrame = false),
        )
        assertEquals(
            UrlNavigationDecision.LOAD_IN_WEBVIEW,
            NavigationPolicy.classifyUrl("http://example.com/embed", isForMainFrame = false),
        )
        assertEquals(
            UrlNavigationDecision.BLOCK_NON_WEB_SCHEME,
            NavigationPolicy.classifyUrl("intent://scan/#Intent;scheme=zxing;end", isForMainFrame = false),
        )
    }

    @Test
    fun googlePlayHttpsLinksStayInTheWebViewAndAreMarkedForNotice() {
        listOf(
            "https://play.google.com/store/apps/details?id=example.app",
            "https://www.play.google.com/store/apps/details?id=example.app",
        ).forEach { url ->
            assertEquals(
                UrlNavigationDecision.LOAD_IN_WEBVIEW_WITH_NOTICE,
                NavigationPolicy.classifyUrl(url),
            )
        }
    }

    @Test
    fun externalNavigationWarningCanBeContinuedUntilTheSessionResets() {
        val session = ExternalNavigationSession()

        assertTrue(session.shouldShowWarningForBlockedTopLevelNavigation())
        session.continueInWeb()
        assertFalse(session.shouldShowWarningForBlockedTopLevelNavigation())
        session.reset()
        assertTrue(session.shouldShowWarningForBlockedTopLevelNavigation())
    }

    @Test
    fun googlePlayNoticeIsShownOnceUntilTheWebSessionResets() {
        val session = GooglePlayNoticeSession()

        assertTrue(session.markShownIfFirstVisit())
        assertFalse(session.markShownIfFirstVisit())
        session.reset()
        assertTrue(session.markShownIfFirstVisit())
    }

    @Test
    fun BackHidesFullscreenBeforeHistoryThenExitsWhenHistoryIsEmpty() {
        assertEquals(
            BackAction.HIDE_FULLSCREEN,
            NavigationPolicy.resolveBack(isFullscreen = true, webViewCanGoBack = true),
        )
        assertEquals(
            BackAction.GO_BACK,
            NavigationPolicy.resolveBack(isFullscreen = false, webViewCanGoBack = true),
        )
        assertEquals(
            BackAction.EXIT_APP,
            NavigationPolicy.resolveBack(isFullscreen = false, webViewCanGoBack = false),
        )
    }

    @Test
    fun tvUserAgentUsesWindowsDesktopFormWithoutChangingTheInstalledChromeVersion() {
        val defaultUserAgent =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.6778.81 Mobile Safari/537.36"
        val userAgent = BrowserUserAgentPolicy.forTv(defaultUserAgent)

        assertTrue(userAgent.contains("(Windows NT 10.0; Win64; x64)"))
        assertTrue(userAgent.contains("Chrome/131.0.6778.81"))
        assertTrue(userAgent.endsWith("Safari/537.36"))
        assertFalse(userAgent.contains("Android"))
        assertFalse(userAgent.contains(" Mobile "))
    }

    @Test
    fun aNullOrMalformedUrlIsBlocked() {
        assertEquals(UrlNavigationDecision.BLOCK_NON_WEB_SCHEME, NavigationPolicy.classifyUrl(null))
        assertEquals(UrlNavigationDecision.BLOCK_NON_WEB_SCHEME, NavigationPolicy.classifyUrl("not a URL"))
    }

    @Test
    fun trackerAndAdHostsAreBlockedIncludingSubdomains() {
        assertTrue(RequestBlockPolicy.isBlocked("https://www.google-analytics.com/g/collect?v=2"))
        assertTrue(RequestBlockPolicy.isBlocked("https://googleads.g.doubleclick.net/pagead/ads"))
        assertTrue(RequestBlockPolicy.isBlocked("https://www.googletagmanager.com/gtm.js?id=GTM-1"))
        assertTrue(RequestBlockPolicy.isBlocked("https://sb.scorecardresearch.com/beacon.js"))
    }

    @Test
    fun tiktokHostsAndLookAlikeHostsAreNeverBlocked() {
        assertFalse(RequestBlockPolicy.isBlocked("https://www.tiktok.com/foryou"))
        assertFalse(RequestBlockPolicy.isBlocked("https://v16-webapp-prime.tiktok.com/video/tos/abc"))
        assertFalse(RequestBlockPolicy.isBlocked("https://p16-sign.tiktokcdn.com/obj/image.jpeg"))
        // A host that merely ends with a blocked name without the dot
        // boundary is a different host and must not be blocked.
        assertFalse(RequestBlockPolicy.isBlocked("https://notdoubleclick.net/ads.js"))
        assertFalse(RequestBlockPolicy.isBlocked("https://doubleclick.net.example.com/ads.js"))
    }

    @Test
    fun fontsAndOtherAssetsLoadOnlyTrackerHostsAreBlocked() {
        // TikTok's icons are an icon font; blocking font files broke them in
        // 1.0.5, so fonts load again since 1.0.6.
        assertFalse(RequestBlockPolicy.isBlocked("https://p16-sign.tiktokcdn.com/fonts/TikTokFont.woff2"))
        assertFalse(RequestBlockPolicy.isBlocked("https://fonts.gstatic.com/s/roboto/v30/font.ttf"))
        assertFalse(RequestBlockPolicy.isBlocked("https://p16-sign.tiktokcdn.com/obj/photo.jpg"))
        assertFalse(RequestBlockPolicy.isBlocked("https://www.tiktok.com/assets/app.js"))
        assertFalse(RequestBlockPolicy.isBlocked(null))
        assertFalse(RequestBlockPolicy.isBlocked(""))
    }
}
