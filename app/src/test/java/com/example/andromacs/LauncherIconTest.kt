package com.example.andromacs

import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.Xml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Guard for the launcher icon (T-374).
 *
 * The adaptive icon is a hand conversion of the owner's `andromacs-icon2.svg`
 * (512x512 canvas) into two vector layers. Three things can go wrong without
 * failing the build:
 *
 * - `android:pathData` is parsed at inflation, not by aapt2 — a typo shows up
 *   as a default icon on the device;
 * - an element of the SVG can be lost in the conversion;
 * - the artwork can grow past the adaptive-icon safe zone (circle 66dp of the
 *   108dp layer) — a launcher mask then crops it.
 *
 * The layers are really rendered (Robolectric NATIVE graphics) and probed at
 * points given in the coordinates of the SVG, so every expectation can be
 * checked against the source file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {

    private val resources: Resources
        get() = RuntimeEnvironment.getApplication().resources

    @Test
    fun `both launcher icons are adaptive icons over the two vector layers`() {
        val app = RuntimeEnvironment.getApplication()
        val info: ApplicationInfo = app.packageManager.getApplicationInfo(app.packageName, 0)
        assertEquals(R.mipmap.ic_launcher, info.icon)
        // `android:roundIcon` is not readable through the SDK (the API 36 stubs
        // have no ApplicationInfo.roundIcon); the layers of its target are
        // pinned below.

        val expected = mapOf(
            "background" to R.drawable.ic_launcher_background,
            "foreground" to R.drawable.ic_launcher_foreground,
        )
        assertEquals(expected, adaptiveLayers(R.mipmap.ic_launcher))
        assertEquals(expected, adaptiveLayers(R.mipmap.ic_launcher_round))

        // The path the launcher takes: a broken pathData fails right here.
        val icon = app.packageManager.getApplicationIcon(info) as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
    }

    @Test
    fun `every element of the source svg is rendered`() {
        val image = render(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)

        val failures = mutableListOf<String>()
        for (element in FLAT_ELEMENTS) {
            val actual = image.getPixel(pixelOf(element.x), pixelOf(element.y))
            // RGB is pinned exactly, alpha must be fully opaque.
            if (Color.alpha(actual) != 0xFF || (actual and 0xFFFFFF) != element.colour) {
                failures += "${element.name}: expected ${hex(element.colour)}, got ${hex(actual)}"
            }
        }
        // <linearGradient id="bg" x1=0 y1=0 x2=1 y2=1>: 0x2D1F50 -> 0x140B26
        // along the diagonal of the layer (checked at the layer's own dp).
        failures += colourCloseTo("bg top-left", sampleDp(image, 1f, 1f), 0x2D1F50, 3)
        failures += colourCloseTo("bg middle", sampleDp(image, 1f, 107f), 0x20153B, 3)
        failures += colourCloseTo("bg bottom-right", sampleDp(image, 107f, 107f), 0x140B26, 3)
        // <radialGradient id="emacs" cx=0.38 cy=0.32 r=0.75>: the highlight sits
        // in the upper-left of the circle, the rim shade in the lower-right.
        failures += colourCloseTo("emacs highlight", sampleSvg(image, 90f, 150f), 0x976DD1, 8)
        failures += colourCloseTo("emacs shade", sampleSvg(image, 420f, 400f), 0x4A2978, 8)

        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `the artwork stays inside the 66dp safe zone`() {
        val image = render(R.drawable.ic_launcher_foreground)
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)

        val centre = image.width / 2f
        var farthest = 0f
        var painted = 0
        for (index in pixels.indices) {
            if (Color.alpha(pixels[index]) == 0) continue
            painted++
            val x = index % image.width + 0.5f
            val y = index / image.width + 0.5f
            farthest = max(farthest, hypot(x - centre, y - centre))
        }
        assertTrue("foreground layer is empty", painted > 1_000)
        val farthestDp = farthest / SCALE
        assertTrue(
            "artwork reaches $farthestDp dp from the centre, safe zone is $SAFE_RADIUS_DP dp",
            farthestDp <= SAFE_RADIUS_DP,
        )
    }

    // --- helpers ---------------------------------------------------------

    /** `adaptive-icon` layer name -> drawable resource id. */
    private fun adaptiveLayers(icon: Int): Map<String, Int> {
        val parser = resources.getLayout(icon)
        val layers = linkedMapOf<String, Int>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.depth == 1) assertEquals("adaptive-icon", parser.name)
            if (parser.name == "background" || parser.name == "foreground") {
                layers[parser.name] = parser.getAttributeResourceValue(NS_ANDROID, "drawable", 0)
            }
        }
        return layers
    }

    /** The layers as a launcher paints them: [SCALE] px per dp of the 108dp layer. */
    private fun render(vararg layers: Int): Bitmap {
        val size = SIDE_DP * SCALE
        val image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        for (layer in layers) {
            val drawable: Drawable = resources.getDrawable(layer, null)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        }
        return image
    }

    private fun sampleDp(image: Bitmap, x: Float, y: Float): Int =
        image.getPixel((x * SCALE).toInt(), (y * SCALE).toInt())

    /** Pixel of the probe at a point of the 512x512 SVG canvas. */
    private fun sampleSvg(image: Bitmap, x: Float, y: Float): Int =
        image.getPixel(pixelOf(x), pixelOf(y))

    private fun pixelOf(svgCoordinate: Float): Int =
        ((CENTRE_DP + (svgCoordinate - placement.pivot) * placement.scale) * SCALE).toInt()

    /** The outer `<group>` of the foreground: how the SVG canvas sits in the layer. */
    private class Placement(val scale: Float, val pivot: Float)

    private val placement: Placement by lazy {
        val parser = resources.getLayout(R.drawable.ic_launcher_foreground)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "group") continue
            fun attr(name: String) = parser.getAttributeValue(NS_ANDROID, name).toFloat()

            assertEquals("uniform scale", attr("scaleX"), attr("scaleY"), 0f)
            assertEquals("square pivot", attr("pivotX"), attr("pivotY"), 0f)
            assertEquals("centred on x", CENTRE_DP, attr("translateX") + attr("pivotX"), 0.01f)
            assertEquals("centred on y", CENTRE_DP, attr("translateY") + attr("pivotY"), 0.01f)
            return@lazy Placement(attr("scaleX"), attr("pivotX"))
        }
        throw AssertionError("ic_launcher_foreground has no outer <group>")
    }

    /** Empty when the colour is within [tolerance] per channel, else the failure. */
    private fun colourCloseTo(
        name: String,
        actual: Int,
        expected: Int,
        tolerance: Int,
    ): List<String> {
        val drift = listOf(
            Color.red(actual) - Color.red(expected),
            Color.green(actual) - Color.green(expected),
            Color.blue(actual) - Color.blue(expected),
        ).maxOf { abs(it) }
        return if (drift <= tolerance) emptyList()
        else listOf("$name: expected ~${hex(expected)} (±$tolerance), got ${hex(actual)}")
    }

    private fun hex(colour: Int): String = String.format("#%06X", 0xFFFFFF and colour)

    private class Element(val name: String, val x: Float, val y: Float, val colour: Int)

    companion object {
        private const val NS_ANDROID = "http://schemas.android.com/apk/res/android"

        /** Side of an adaptive-icon layer and radius of its safe circle, in dp. */
        private const val SIDE_DP = 108
        private const val SAFE_RADIUS_DP = 33f
        private const val CENTRE_DP = 54f
        private const val SCALE = 8

        /**
         * Flat-filled parts of the SVG, each probed at a point well inside it.
         * The points are in the 512x512 canvas **after** the `transform` of the
         * SVG (phone ×1.22 about the canvas centre, Android badge ×0.94 about
         * its own centre, moved to (408, 104)).
         */
        private val FLAT_ELEMENTS = listOf(
            // A white disc under the gradient disc: the same path must not carry
            // both, the platform paints that stroke with the fill's gradient.
            Element("white ring of the emacs circle", 256f, 24f, 0xFFFFFF),
            Element("phone body", 177.92f, 285.28f, 0xFFFFFF),
            Element("phone screen", 199.88f, 138.88f, 0x2A1846),
            Element("speaker", 256f, 107.77f, 0x2A1846),
            Element("home button", 256f, 401.18f, 0x2A1846),
            Element("the E", 271.86f, 251.12f, 0xE9DCFF),
            Element("android badge base", 408f, 144.42f, 0x140B26),
            Element("android head", 408f, 100.24f, 0x3DDC84),
            Element("android eye", 389.2f, 104f, 0x140B26),
            Element("android antenna", 376.04f, 73.92f, 0x3DDC84),
        )
    }
}
