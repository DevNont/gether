package com.triptogether.core.data.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class SlipUrlsTest {
    @Test
    @DisplayName("A production download URL yields the decoded Storage object path")
    fun productionUrl() {
        val url =
            "https://firebasestorage.googleapis.com/v0/b/triptogether-703c3.firebasestorage.app/o/" +
                "trips%2Ft1%2Fslips%2Fe1%2Fabc.jpg?alt=media&token=deadbeef"
        assertEquals("trips/t1/slips/e1/abc.jpg", slipObjectPath(url))
    }

    @Test
    @DisplayName("An emulator download URL yields the same path, which getReferenceFromUrl cannot do")
    fun emulatorUrl() {
        val url =
            "http://10.0.2.2:9199/v0/b/triptogether-703c3.firebasestorage.app/o/" +
                "trips%2Ft1%2Fslips%2Fe1%2Fabc.jpg?alt=media&token=deadbeef"
        assertEquals("trips/t1/slips/e1/abc.jpg", slipObjectPath(url))
    }

    @Test
    @DisplayName("A URL without a query string still decodes")
    fun noQueryString() {
        val url = "https://firebasestorage.googleapis.com/v0/b/bucket/o/trips%2Ft1%2Fcover.jpg"
        assertEquals("trips/t1/cover.jpg", slipObjectPath(url))
    }

    @Test
    @DisplayName("A path outside trips/ is rejected so a corrupt entry cannot delete someone else's file")
    fun outsideTrips() {
        val url = "https://firebasestorage.googleapis.com/v0/b/bucket/o/users%2Fu1%2Favatar.jpg"
        assertNull(slipObjectPath(url))
    }

    @Test
    @DisplayName("Blank, non-URL and gs:// inputs return null instead of throwing")
    fun unrecognisedInputs() {
        assertNull(slipObjectPath(""))
        assertNull(slipObjectPath("not a url"))
        assertNull(slipObjectPath("gs://bucket/trips/t1/slips/e1/abc.jpg"))
    }
}
