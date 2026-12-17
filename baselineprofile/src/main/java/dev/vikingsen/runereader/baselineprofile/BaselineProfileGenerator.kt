package dev.vikingsen.runereader.baselineprofile

import android.content.Intent
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates Baseline Profiles and Startup Profiles for Rune Reader covering:
 * 1. Cold start to Home/Library
 * 2. Scrolling Home carousels and Library grid
 * 3. Opening and paging/scrolling in the Comic (CBZ) and EPUB readers
 *
 * Run via: `./gradlew :app:generateReleaseBaselineProfile`
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val targetPackageName: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: "dev.vikingsen.runereader"

    @Test
    fun generateStartupProfile() {
        rule.collect(
            packageName = targetPackageName,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
            ensureOnHomeScreen()
        }
    }

    @Test
    fun generateUserJourneysProfile() {
        rule.collect(
            packageName = targetPackageName,
            includeInStartupProfile = false,
        ) {
            pressHome()
            startActivityAndWait()
            ensureOnHomeScreen()

            // 1. Open and page through Comic (CBZ) reader via ACTION_VIEW
            openSampleAndPageThrough(
                fileName = "sample_comic_1.cbz",
                mimeType = BaselineProfileSampleProvider.MIME_CBZ,
                pagesForward = 4,
            )

            // 2. Open and page/scroll through EPUB reader via ACTION_VIEW
            openSampleAndPageThrough(
                fileName = "sample_book_1.epub",
                mimeType = BaselineProfileSampleProvider.MIME_EPUB,
                pagesForward = 4,
            )

            // Seed additional local items so Home carousels and Library grid are populated
            importSampleQuietly("sample_comic_2.cbz", BaselineProfileSampleProvider.MIME_CBZ)
            importSampleQuietly("sample_comic_3.cbz", BaselineProfileSampleProvider.MIME_CBZ)
            importSampleQuietly("sample_comic_4.cbz", BaselineProfileSampleProvider.MIME_CBZ)

            // 3. Scroll Home screen feed and carousels
            navigateToTab("Home")
            scrollHomeScreen()

            // 4. Switch to Library and scroll Library grid
            navigateToTab("Library")
            scrollLibraryScreen()
        }
    }

    private fun MacrobenchmarkScope.ensureOnHomeScreen() {
        device.waitForIdle()
        // If starting fresh on LoginScreen, enter Local Only mode
        if (device.hasObject(By.text("Home"))) {
            return
        }
        val localOnlyButton = device.wait(Until.findObject(By.text("Use Local Only")), 3_000)
            ?: run {
                // Scroll down on LoginScreen to reveal the Local Only button on smaller screens
                val w = device.displayWidth
                val h = device.displayHeight
                device.swipe(w / 2, (h * 0.8).toInt(), w / 2, (h * 0.2).toInt(), 20)
                device.waitForIdle()
                device.wait(Until.findObject(By.text("Use Local Only")), 3_000)
            }
        localOnlyButton?.click()
        device.wait(Until.hasObject(By.text("Home")), 10_000)
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.openSampleAndPageThrough(
        fileName: String,
        mimeType: String,
        pagesForward: Int,
    ) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setPackage(targetPackageName)
            setDataAndType(BaselineProfileSampleProvider.sampleUri(fileName), mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityAndWait(intent)
        device.waitForIdle()

        // Wait briefly for archive/EPUB import & first page render
        Thread.sleep(1_500)

        val w = device.displayWidth
        val h = device.displayHeight
        val centerY = h / 2

        // Page forward (swipe right-to-left)
        repeat(pagesForward) {
            device.swipe((w * 0.85).toInt(), centerY, (w * 0.15).toInt(), centerY, 15)
            device.waitForIdle()
        }

        // Page back (swipe left-to-right)
        repeat(2) {
            device.swipe((w * 0.15).toInt(), centerY, (w * 0.85).toInt(), centerY, 15)
            device.waitForIdle()
        }

        // Toggle reader HUD by tapping center, then dismiss and exit reader
        device.click(w / 2, centerY)
        device.waitForIdle()
        device.pressBack()
        device.wait(Until.hasObject(By.text("Home")), 5_000)
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.importSampleQuietly(fileName: String, mimeType: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setPackage(targetPackageName)
            setDataAndType(BaselineProfileSampleProvider.sampleUri(fileName), mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityAndWait(intent)
        Thread.sleep(800)
        device.pressBack()
        device.wait(Until.hasObject(By.text("Home")), 5_000)
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.navigateToTab(label: String) {
        val tab = device.wait(Until.findObject(By.text(label)), 5_000)
        tab?.click()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.scrollHomeScreen() {
        val w = device.displayWidth
        val h = device.displayHeight

        val homeFeed = device.findObject(By.res("home_feed_list"))
        if (homeFeed != null) {
            homeFeed.setGestureMargin(w / 8)
            homeFeed.fling(Direction.DOWN)
            device.waitForIdle()
            homeFeed.fling(Direction.UP)
            device.waitForIdle()
        } else {
            device.swipe(w / 2, (h * 0.75).toInt(), w / 2, (h * 0.25).toInt(), 20)
            device.waitForIdle()
            device.swipe(w / 2, (h * 0.25).toInt(), w / 2, (h * 0.75).toInt(), 20)
            device.waitForIdle()
        }

        // Horizontal carousel swipe across the upper/mid carousel area
        val carouselY = (h * 0.35).toInt()
        device.swipe((w * 0.85).toInt(), carouselY, (w * 0.15).toInt(), carouselY, 20)
        device.waitForIdle()
        device.swipe((w * 0.15).toInt(), carouselY, (w * 0.85).toInt(), carouselY, 20)
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.scrollLibraryScreen() {
        val w = device.displayWidth
        val h = device.displayHeight

        // Scroll Library grid down and back up
        device.swipe(w / 2, (h * 0.75).toInt(), w / 2, (h * 0.25).toInt(), 20)
        device.waitForIdle()
        device.swipe(w / 2, (h * 0.25).toInt(), w / 2, (h * 0.75).toInt(), 20)
        device.waitForIdle()
    }
}
