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
 * Guard for the launcher icon (T-374, T-375).
 *
 * The adaptive icon is a hand conversion of the owner's `andromacs-icon3.svg`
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
            val actual = image.getPixel(pixelX(element.x), pixelY(element.y))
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
        // <radialGradient id="emacs" cx=0.35 cy=0.3 r=0.8> over the badge at
        // (256, 300) r=135: the highlight sits in its upper-left, the rim shade
        // in its lower-right.  The middle stop of the SVG is at 0.55, the
        // layer's at 0.5, hence the loose tolerance.
        failures += colourCloseTo("badge highlight", sampleSvg(image, 170f, 300f), 0x906BCE, 8)
        failures += colourCloseTo("badge shade", sampleSvg(image, 350f, 370f), 0x522F87, 8)
        // <ellipse cx=215 cy=240 rx=70 ry=38 fill="#ffffff" opacity="0.12">:
        // 12% of white over the gradient.
        failures += colourCloseTo("badge gloss", sampleSvg(image, 175f, 262f), 0xAB8FDD, 10)
        // The legs are drawn behind the badge: where the badge covers a leg,
        // the pixel is the gradient, not green.
        failures += colourCloseTo("leg behind the badge", sampleSvg(image, 246f, 398f), 0x613B9C, 8)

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

    @Test
    fun `the launcher label is Andromacs`() {
        val app = RuntimeEnvironment.getApplication()
        val info: ApplicationInfo = app.packageManager.getApplicationInfo(app.packageName, 0)
        assertEquals("Andromacs", app.getString(R.string.app_name))
        assertEquals("Andromacs", info.loadLabel(app.packageManager).toString())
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
        image.getPixel(pixelX(x), pixelY(y))

    private fun pixelX(svgX: Float): Int =
        ((CENTRE_DP + (svgX - placement.centreX) * placement.scale) * SCALE).toInt()

    private fun pixelY(svgY: Float): Int =
        ((CENTRE_DP + (svgY - placement.centreY) * placement.scale) * SCALE).toInt()

    /**
     * The outer `<group>` of the foreground: the SVG point that lands on the
     * centre of the layer, and the scale.  A group maps `pivot` to
     * `pivot + translate` and scales about it.
     */
    private class Placement(val scale: Float, val centreX: Float, val centreY: Float)

    private val placement: Placement by lazy {
        val parser = resources.getLayout(R.drawable.ic_launcher_foreground)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "group") continue
            fun attr(name: String) = parser.getAttributeValue(NS_ANDROID, name).toFloat()

            assertEquals("uniform scale", attr("scaleX"), attr("scaleY"), 0f)
            val scale = attr("scaleX")
            fun centre(pivot: Float, translate: Float) =
                pivot + (CENTRE_DP - pivot - translate) / scale
            return@lazy Placement(
                scale,
                centre(attr("pivotX"), attr("translateX")),
                centre(attr("pivotY"), attr("translateY")),
            )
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
         * The points are in the 512x512 canvas of the source file (inner
         * `transform` attributes applied, the outer `translate(0 -10)` is not:
         * the foreground folds it into its own group).
         */
        private val FLAT_ELEMENTS = listOf(
            // Rings of the badge are discs: the same path must not carry both
            // a gradient and a stroke, the platform paints that stroke with
            // the fill's gradient.
            Element("dark rim of the badge", 256f, 157.25f, 0x140B26),
            Element("white ring of the badge", 256f, 165f, 0xFFFFFF),
            Element("the E (scale 0.9 applied)", 216.4f, 255f, 0xFFFFFF),
            Element("head", 256f, 130f, 0x3DDC84),
            Element("head outline", 256f, 92f, 0x140B26),
            Element("eye", 222f, 140f, 0x140B26),
            Element("antenna", 202f, 95f, 0x3DDC84),
            Element("antenna outline", 207.17f, 91.96f, 0x140B26),
            Element("arm", 104f, 282f, 0x3DDC84),
            Element("arm outline", 108.65f, 325.39f, 0x140B26),
            // legL ends at (198, 405): inside clipPath#front, so it lies over
            // the badge there.
            Element("leg over the badge", 198f, 405f, 0x3DDC84),
        )
    }
}
