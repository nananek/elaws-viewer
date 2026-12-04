package jp.nananek.elaws.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ApiClientTest {
    @Test
    fun normalizesBareHostToApiV1() {
        assertEquals(
            "https://example.com/api/v1/",
            ApiClient.normalizeServerUrl("example.com"),
        )
    }

    @Test
    fun keepsExistingApiPath() {
        assertEquals(
            "https://example.com/api/v1/",
            ApiClient.normalizeServerUrl("https://example.com/api/v1"),
        )
    }

    @Test
    fun keepsApiPrefixAndAppendsV1() {
        assertEquals(
            "https://example.com/api/v1/",
            ApiClient.normalizeServerUrl("https://example.com/api"),
        )
    }
}
