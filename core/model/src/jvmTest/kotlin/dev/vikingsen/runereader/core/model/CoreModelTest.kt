package dev.vikingsen.runereader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreModelTest {

    @Test
    fun `ContentFormat fromKavitaInt maps known and unknown values`() {
        assertEquals(ContentFormat.IMAGE, ContentFormat.fromKavitaInt(0))
        assertEquals(ContentFormat.ARCHIVE, ContentFormat.fromKavitaInt(1))
        assertEquals(ContentFormat.UNKNOWN, ContentFormat.fromKavitaInt(2))
        assertEquals(ContentFormat.EPUB, ContentFormat.fromKavitaInt(3))
        assertEquals(ContentFormat.PDF, ContentFormat.fromKavitaInt(4))
        assertEquals(ContentFormat.UNKNOWN, ContentFormat.fromKavitaInt(-1))
        assertEquals(ContentFormat.UNKNOWN, ContentFormat.fromKavitaInt(999))
    }

    @Test
    fun `ContentFormat isComicReadable is true for IMAGE, ARCHIVE, PDF, and EPUB`() {
        assertTrue(ContentFormat.IMAGE.isComicReadable)
        assertTrue(ContentFormat.ARCHIVE.isComicReadable)
        assertTrue(ContentFormat.PDF.isComicReadable)
        assertTrue(ContentFormat.EPUB.isComicReadable)
        assertTrue(ContentFormat.EPUB.isEpub)
        assertFalse(ContentFormat.PDF.isEpub)
        assertFalse(ContentFormat.UNKNOWN.isComicReadable)
    }

    @Test
    fun `LibraryType fromKavitaInt maps known and unknown values`() {
        assertEquals(LibraryType.MANGA, LibraryType.fromKavitaInt(0))
        assertEquals(LibraryType.COMIC, LibraryType.fromKavitaInt(1))
        assertEquals(LibraryType.BOOK, LibraryType.fromKavitaInt(2))
        assertEquals(LibraryType.IMAGE, LibraryType.fromKavitaInt(3))
        assertEquals(LibraryType.LIGHT_NOVEL, LibraryType.fromKavitaInt(4))
        assertEquals(LibraryType.COMIC_VINE, LibraryType.fromKavitaInt(5))
        assertEquals(LibraryType.UNKNOWN, LibraryType.fromKavitaInt(-1))
        assertEquals(LibraryType.UNKNOWN, LibraryType.fromKavitaInt(42))
    }

    @Test
    fun `SeriesSortField fromKavitaInt maps known values and defaults to SORT_NAME`() {
        assertEquals(SeriesSortField.SORT_NAME, SeriesSortField.fromKavitaInt(1))
        assertEquals(SeriesSortField.CREATED_DATE, SeriesSortField.fromKavitaInt(2))
        assertEquals(SeriesSortField.LAST_MODIFIED_DATE, SeriesSortField.fromKavitaInt(3))
        assertEquals(SeriesSortField.LAST_CHAPTER_ADDED, SeriesSortField.fromKavitaInt(4))
        assertEquals(SeriesSortField.TIME_TO_READ, SeriesSortField.fromKavitaInt(5))
        assertEquals(SeriesSortField.RELEASE_YEAR, SeriesSortField.fromKavitaInt(6))
        assertEquals(SeriesSortField.READ_PROGRESS, SeriesSortField.fromKavitaInt(7))
        assertEquals(SeriesSortField.SORT_NAME, SeriesSortField.fromKavitaInt(99))
    }

    @Test
    fun `KavitaImage cacheId produces distinct logical keys without credentials`() {
        assertEquals("series_10", KavitaImage.SeriesCover(10, "s1").cacheId)
        assertEquals("volume_20", KavitaImage.VolumeCover(20, "s1").cacheId)
        assertEquals("chapter_30", KavitaImage.ChapterCover(30, "s1").cacheId)
        assertEquals("collection_40", KavitaImage.CollectionCover(40, "s1").cacheId)
        assertEquals("readinglist_50", KavitaImage.ReadingListCover(50, "s1").cacheId)
        assertEquals("page_30_4", KavitaImage.ReaderPage(30, 4, "s1").cacheId)
        assertEquals("thumb_30_4", KavitaImage.ReaderThumbnail(30, 4, "s1").cacheId)
    }

    @Test
    fun `PageSource subtypes expose pageNumber and expected payloads`() {
        val localFile = PageSource.LocalFile(pageNumber = 0, filePath = "/data/user/0/app/files/offline_pages/1/0")
        val kavitaStream = PageSource.KavitaStream(pageNumber = 3, chapterId = 42)
        val localCbz = PageSource.LocalCbzArchive(
            pageNumber = 5,
            localComicId = 7L,
            uri = "content://com.android.externalstorage.documents/document/1",
            entryName = "006.jpg",
        )

        assertEquals(0, localFile.pageNumber)
        assertEquals("/data/user/0/app/files/offline_pages/1/0", localFile.filePath)
        assertEquals(3, kavitaStream.pageNumber)
        assertEquals(42, kavitaStream.chapterId)
        assertEquals(5, localCbz.pageNumber)
        assertEquals(7L, localCbz.localComicId)
        assertEquals("006.jpg", localCbz.entryName)
    }

    @Test
    fun `ReaderSpread primaryPageIndex returns pageIndex for Single and leadingPageIndex for Double`() {
        val single = ReaderSpread.Single(pageIndex = 4)
        val double = ReaderSpread.Double(leadingPageIndex = 6, trailingPageIndex = 7)

        assertEquals(4, single.primaryPageIndex)
        assertEquals(6, double.primaryPageIndex)
    }

    @Test
    fun `AppPreferences defaults match specification`() {
        val prefs = AppPreferences()
        assertNull(prefs.serverUrl)
        assertNull(prefs.username)
        assertFalse(prefs.isLocalOnlyMode)
        assertNull(prefs.selectedLibraryId)
        assertEquals(ReaderMode.LTR, prefs.defaultReaderMode)
        assertEquals(FitMode.SCREEN, prefs.defaultFitMode)
        assertEquals(DoublePageMode.AUTO, prefs.defaultDoublePageMode)
        assertTrue(prefs.coverOffsetEnabled)
        assertFalse(prefs.volumeKeysEnabled)
        assertEquals(ReaderBackground.PURE_BLACK, prefs.readerBackground)
        assertTrue(prefs.showPageCounterWhenHudHidden)
        assertEquals(PrefetchScope.NEXT_CHAPTER, prefs.prefetchScope)
        assertTrue(prefs.prefetchWifiOnly)
        assertEquals(512, prefs.prefetchCacheLimitMb)
        assertFalse(prefs.downloadsWifiOnly)
        assertFalse(prefs.downloadNotificationPromptShown)
        assertEquals(EpubFontFamily.SERIF, prefs.epubFontFamily)
        assertEquals(18, prefs.epubFontSizeSp)
        assertEquals(1.5f, prefs.epubLineHeightMultiplier)
        assertEquals(20, prefs.epubHorizontalMarginDp)
        assertEquals(EpubTextAlign.START, prefs.epubTextAlign)
        assertEquals(EpubTheme.DARK, prefs.epubTheme)
        assertEquals(EpubLayoutMode.PAGINATED, prefs.epubLayoutMode)
        assertEquals(DoublePageMode.AUTO, prefs.epubSpreadMode)
    }

    @Test
    fun `AuthState and Offline models instantiate with expected defaults`() {
        val profile = ServerProfile(
            id = "s1",
            name = "kavita.example.com",
            serverUrl = "https://kavita.example.com",
            username = "reader",
        )
        val auth = AuthState.Authenticated(profiles = listOf(profile), activeServerId = "s1")
        assertFalse(auth.sessionExpired)
        assertEquals("https://kavita.example.com", auth.serverUrl)
        assertEquals("reader", auth.username)
        assertEquals("kavita.example.com", defaultServerProfileName("https://kavita.example.com/kavita/"))

        val stats = OfflineStorageStats(
            pinnedBytes = 1024L,
            prefetchBytes = 2048L,
            pinnedChapterCount = 2,
            prefetchCacheLimitMb = 512,
        )
        assertEquals(1024L, stats.pinnedBytes)

        val summary = PinnedChapterSummary(
            chapterId = 1,
            seriesId = 2,
            volumeId = 3,
            seriesName = "Series",
            chapterTitle = "Chapter 1",
            totalPages = 20,
            downloadedPages = 20,
            totalBytes = 4096L,
            status = DownloadStatus.DOWNLOADED,
        )
        assertEquals(DownloadStatus.DOWNLOADED, summary.status)
    }
}
