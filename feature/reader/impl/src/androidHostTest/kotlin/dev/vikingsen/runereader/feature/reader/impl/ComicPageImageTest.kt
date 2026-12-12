package dev.vikingsen.runereader.feature.reader.impl

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.vikingsen.runereader.core.model.PageSource
import dev.vikingsen.runereader.feature.reader.impl.resources.Res
import dev.vikingsen.runereader.feature.reader.impl.resources.reader_page_image_cd
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp")
class ComicPageImageTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTempPng(): File {
        val file = File.createTempFile("comic_page_test_", ".png")
        file.deleteOnExit()
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        return file
    }

    @Test
    fun `null pageSource shows loading indicator`() {
        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ComicPageImage(
                    pageIndex = 0,
                    pageSource = null,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assertIsDisplayed()
    }

    @Test
    fun `invalid pageSource shows error fallback with single page contentDescription`() {
        val pageDesc = runBlocking { getString(Res.string.reader_page_image_cd, 2) }

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ComicPageImage(
                    pageIndex = 1,
                    pageSource = PageSource.LocalFile(
                        pageNumber = 1,
                        filePath = "/nonexistent/comic_page_missing.png",
                    ),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithContentDescription(pageDesc).assertIsDisplayed()
    }

    @Test
    fun `valid pageSource loads image and clears loading indicator`() {
        val imageFile = createTempPng()
        val pageDesc = runBlocking { getString(Res.string.reader_page_image_cd, 1) }

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ComicPageImage(
                    pageIndex = 0,
                    pageSource = PageSource.LocalFile(
                        pageNumber = 0,
                        filePath = imageFile.absolutePath,
                    ),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithContentDescription(pageDesc).assertIsDisplayed()
    }

    @Test
    fun `changing pageSource from invalid to valid resets error state and loads image`() {
        val imageFile = createTempPng()
        val pageDesc = runBlocking { getString(Res.string.reader_page_image_cd, 1) }
        var pageSource by mutableStateOf<PageSource?>(
            PageSource.LocalFile(
                pageNumber = 0,
                filePath = "/nonexistent/comic_page_missing.png",
            ),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ComicPageImage(
                    pageIndex = 0,
                    pageSource = pageSource,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithContentDescription(pageDesc).assertIsDisplayed()

        pageSource = PageSource.LocalFile(
            pageNumber = 0,
            filePath = imageFile.absolutePath,
        )
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithContentDescription(pageDesc).assertIsDisplayed()
    }
}
