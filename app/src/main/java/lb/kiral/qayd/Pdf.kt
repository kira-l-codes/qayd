package lb.kiral.qayd

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater

/**
 * A small PDF writer, so the statement leaves the phone as a real document without a printing
 * library: one A4 page per picture, the pixels kept exactly as they were drawn and compressed
 * losslessly. What the shopkeeper sees on screen is what comes out of the printer, Arabic shaping
 * included, because the page is the same drawing.
 */
object Pdf {

    private const val PAGE_W = 595f
    private const val PAGE_H = 842f

    fun write(pages: List<Bitmap>, file: File): File {
        require(pages.isNotEmpty()) { "a pdf needs a page" }
        val out = ByteArrayOutputStream()
        val offsets = HashMap<Int, Int>()
        val images = ArrayList<ByteArray>(pages.size)

        fun text(value: String) {
            out.write(value.toByteArray(Charsets.ISO_8859_1))
        }

        fun beginObject(number: Int) {
            offsets[number] = out.size()
            text("$number 0 obj\n")
        }

        fun endObject() = text("endobj\n")

        fun stream(body: ByteArray) {
            text("<< /Length ${body.size} >>\nstream\n")
            out.write(body)
            text("\nendstream\n")
        }

        text("%PDF-1.4\n")

        // One catalog, one page tree, then three objects per page: the page, its content, its image.
        val kids = (0 until pages.size).joinToString(" ") { "${3 + it * 3} 0 R" }

        beginObject(1)
        text("<< /Type /Catalog /Pages 2 0 R >>\n")
        endObject()

        beginObject(2)
        text("<< /Type /Pages /Count ${pages.size} /Kids [ $kids ] >>\n")
        endObject()

        pages.forEachIndexed { index, page ->
            val base = 3 + index * 3
            beginObject(base)
            text(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $PAGE_W $PAGE_H] " +
                    "/Resources << /XObject << /Im0 ${base + 2} 0 R >> >> " +
                    "/Contents ${base + 1} 0 R >>\n"
            )
            endObject()

            beginObject(base + 1)
            stream("q $PAGE_W 0 0 $PAGE_H 0 0 cm /Im0 Do Q".toByteArray(Charsets.ISO_8859_1))
            endObject()

            val pixels = compress(page)
            images += pixels
            beginObject(base + 2)
            text(
                "<< /Type /XObject /Subtype /Image /Width ${page.width} /Height ${page.height} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode " +
                    "/Length ${pixels.size} >>\nstream\n"
            )
            out.write(pixels)
            text("\nendstream\n")
            endObject()
        }

        val xref = out.size()
        val total = 3 + pages.size * 3
        text("xref\n0 $total\n")
        text("0000000000 65535 f \n")
        for (number in 1 until total) {
            val offset = offsets[number] ?: 0
            text(String.format("%010d 00000 n \n", offset))
        }
        text("trailer\n<< /Size $total /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")

        file.outputStream().use { out.writeTo(it) }
        return file
    }

    /** The page's pixels as RGB, deflated, which keeps every edge of every letter. */
    private fun compress(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val row = IntArray(width)
        val rgb = ByteArray(width * height * 3)
        var at = 0
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width) {
                val pixel = row[x]
                rgb[at++] = ((pixel shr 16) and 0xFF).toByte()
                rgb[at++] = ((pixel shr 8) and 0xFF).toByte()
                rgb[at++] = (pixel and 0xFF).toByte()
            }
        }
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(rgb)
        deflater.finish()
        val out = ByteArrayOutputStream(rgb.size / 4)
        val buffer = ByteArray(64 * 1024)
        while (!deflater.finished()) {
            val read = deflater.deflate(buffer)
            out.write(buffer, 0, read)
        }
        deflater.end()
        return out.toByteArray()
    }
}
