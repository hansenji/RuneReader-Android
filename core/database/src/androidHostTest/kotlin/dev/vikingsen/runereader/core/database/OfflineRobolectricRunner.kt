package dev.vikingsen.runereader.core.database

import org.robolectric.RobolectricTestRunner
import java.io.File

class OfflineRobolectricRunner(testClass: Class<*>) : RobolectricTestRunner(testClass) {
    companion object {
        init {
            val offlineDir = File(
                "/home/hansenji/.m2/repository/org/robolectric/android-all-instrumented/14-robolectric-10818077-i7",
            )
            if (offlineDir.isDirectory &&
                System.getProperty("robolectric.dependency.dir") == null &&
                System.getProperty("robolectric.offline") == null
            ) {
                System.setProperty("robolectric.offline", "true")
                System.setProperty("robolectric.dependency.dir", offlineDir.absolutePath)
            }
        }
    }
}
