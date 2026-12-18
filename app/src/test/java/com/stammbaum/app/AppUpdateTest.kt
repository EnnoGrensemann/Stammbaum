package com.stammbaum.app

import com.google.common.truth.Truth.assertThat
import com.stammbaum.app.data.update.UpdateVersionComparator
import org.junit.Test

class AppUpdateTest {

    @Test
    fun versionComparatorDetectsNewerVersions() {
        assertThat(UpdateVersionComparator.isNewer("v1.1.0", "1.0.0")).isTrue()
        assertThat(UpdateVersionComparator.isNewer("1.2.0", "1.1.0")).isTrue()
        assertThat(UpdateVersionComparator.isNewer("2.0.0", "1.9.9")).isTrue()
        assertThat(UpdateVersionComparator.isNewer("v1.1.0", "1.1.0")).isFalse()
        assertThat(UpdateVersionComparator.isNewer("1.0.0", "1.1.0")).isFalse()
    }

    @Test
    fun parseReleaseReturnsInfoOnlyWhenNewerAndHasApk() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "name": "Stammbaum v1.2.0",
              "body": "Neue Features",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "Stammbaum.apk",
                  "browser_download_url": "https://example.com/Stammbaum.apk",
                  "size": 123456
                }
              ]
            }
        """.trimIndent()

        val newer = UpdateVersionComparator.parseRelease(json, currentVersion = "1.1.0")
        assertThat(newer).isNotNull()
        assertThat(newer?.latestVersion).isEqualTo("1.2.0")
        assertThat(newer?.apkDownloadUrl).isEqualTo("https://example.com/Stammbaum.apk")

        val same = UpdateVersionComparator.parseRelease(json, currentVersion = "1.2.0")
        assertThat(same).isNull()
    }
}
