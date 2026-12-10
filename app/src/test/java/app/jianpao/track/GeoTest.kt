package app.jianpao.track

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    @Test
    fun oneDegreeOfLatitudeAtEquator() {
        val meters = Geo.meters(0.0, 0.0, 1.0, 0.0)
        assertEquals(111_194.9, meters, 1.0)
    }

    @Test
    fun samePointIsZero() {
        assertEquals(0.0, Geo.meters(31.2, 121.5, 31.2, 121.5), 0.001)
    }
}
