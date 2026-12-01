package com.yatrain.app.services.local

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalLiveFeedTest {
    @Test fun `announcement wording matches lead time`() {
        assertEquals("Attention! Your destination, Vashi Station, is approaching. Please prepare to alight.", LocalLiveFeed.announcement("Vashi", 10))
        assertEquals("Attention! You have reached Vashi station. Please alight now.", LocalLiveFeed.announcement("Vashi", 0))
    }
}
