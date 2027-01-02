package io.github.seijikohara.femto.data.goodmiles

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GoodmilesUpdateTest {
    @Test
    fun `reads only version metadata before release notes`() {
        assertEquals(
            GoodmilesVersion("1.4.2", 10402),
            parseGoodmilesVersion("versionCode=10402\nversionName=1.4.2\n\nversionCode=99999"),
        )
    }

    @Test
    fun `rejects absent nonpositive or overflowing codes and blank version names`() {
        listOf(
            "versionName=1.0",
            "versionCode=0\nversionName=1.0",
            "versionCode=-1\nversionName=1.0",
            "versionCode=999999999999999999999999\nversionName=1.0",
            "versionCode=1\nversionName= ",
            "versionCode=1\nversionName=bad\tname",
            "versionCode=1\nversionName=" + "a".repeat(81),
        ).forEach { assertNull(parseGoodmilesVersion(it), it) }
    }
}
