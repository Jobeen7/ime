package com.jobeen.ime.base.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** GitHub API 响应体上限：超限抛错走查不到降级，不整包入内存。 */
class GithubReleaseDigestTest {

    @Test
    fun boundedBody_underAndExactLimit_passes() {
        assertEquals(
            "{\"id\":1}",
            readBoundedGithubBody("{\"id\":1}".byteInputStream(), maxBytes = 1024L),
        )
        assertEquals(
            "abcd",
            readBoundedGithubBody("abcd".byteInputStream(), maxBytes = 4L),
        )
    }

    @Test
    fun boundedBody_overLimit_throws() {
        assertThrows(IOException::class.java) {
            readBoundedGithubBody("abcde".byteInputStream(), maxBytes = 4L)
        }
    }
}
