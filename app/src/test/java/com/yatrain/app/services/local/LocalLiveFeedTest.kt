package com.yatrain.app.services.local

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalLiveFeedTest {
    @Test fun `destination announcement wording matches lead time`() {
        assertEquals("Attention! Your destination, Vashi Station, is approaching. Please prepare to alight.", LocalLiveFeed.announcement("Vashi", 10))
        assertEquals("Attention! You have reached Vashi station. Please alight now.", LocalLiveFeed.announcement("Vashi", 0))
    }

    @Test fun `boarding announcement names the train and station`() {
        assertEquals("Train 99448 will reach Kopar Khairane in about 5 minutes. Please get ready to board.",
            LocalLiveFeed.announcement("Kopar Khairane", 5, LocalLiveFeed.KIND_BOARD, "99448"))
        assertEquals("Attention! Your train is arriving at Thane now.", LocalLiveFeed.announcement("Thane", 0, LocalLiveFeed.KIND_BOARD))
    }
}
