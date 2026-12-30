package io.github.seijikohara.femto.data.camp

/**
 * Minimal zero-dependency ISO/IEC 18004 QR Code encoder (Byte mode, ECC level L, versions 1..6,
 * supporting up to 134 UTF-8 bytes — plenty for local Wi-Fi pairing URLs).
 */
internal data class QrMatrix(
    val size: Int,
    private val modules: BooleanArray,
) {
    fun get(
        x: Int,
        y: Int,
    ): Boolean = modules[y * size + x]

    override fun equals(other: Any?): Boolean =
        other is QrMatrix && size == other.size && modules.contentEquals(other.modules)

    override fun hashCode(): Int = 31 * size + modules.contentHashCode()
}

private data class QrVersion(
    val version: Int,
    val totalCodewords: Int,
    val ecCodewords: Int,
    val alignmentCenter: Int?,
) {
    val size: Int get() = 17 + version * 4
    val dataCodewords: Int get() = totalCodewords - ecCodewords
}

// Single-block ECC-L versions 1..6 (exact ISO/IEC 18004 Table 9 capacities).
private val QR_VERSIONS =
    listOf(
        QrVersion(version = 1, totalCodewords = 26, ecCodewords = 7, alignmentCenter = null),
        QrVersion(version = 2, totalCodewords = 44, ecCodewords = 10, alignmentCenter = 18),
        QrVersion(version = 3, totalCodewords = 70, ecCodewords = 15, alignmentCenter = 22),
        QrVersion(version = 4, totalCodewords = 100, ecCodewords = 20, alignmentCenter = 26),
        QrVersion(version = 5, totalCodewords = 134, ecCodewords = 26, alignmentCenter = 30),
        QrVersion(version = 6, totalCodewords = 172, ecCodewords = 36, alignmentCenter = 34),
    )

// Format info for ECC level L (01) and Mask 0 ((x + y) % 2 == 0 -> 000): 15-bit BCH + XOR 0x5412.
private const val FORMAT_BITS_L_MASK0 = 0x77C4

internal fun encodeQrMatrix(text: String): QrMatrix {
    val payload = text.toByteArray(Charsets.UTF_8)
    val spec =
        QR_VERSIONS.firstOrNull { payload.size + 2 <= it.dataCodewords }
            ?: error("QR payload too long (${payload.size} bytes)")
    val data = buildDataCodewords(payload, spec.dataCodewords)
    val ec = reedSolomon(data, spec.ecCodewords)
    val allCodewords = data + ec
    val size = spec.size
    val grid = BooleanArray(size * size)
    val reserved = BooleanArray(size * size)

    fun setModule(
        x: Int,
        y: Int,
        dark: Boolean,
        fixed: Boolean = true,
    ) {
        grid[y * size + x] = dark
        if (fixed) reserved[y * size + x] = true
    }

    placeFinder(size, 0, 0, ::setModule)
    placeFinder(size, size - 7, 0, ::setModule)
    placeFinder(size, 0, size - 7, ::setModule)
    spec.alignmentCenter?.let { center -> placeAlignment(center, center, ::setModule) }
    for (i in 8 until size - 8) {
        val dark = i % 2 == 0
        setModule(i, 6, dark)
        setModule(6, i, dark)
    }
    setModule(8, size - 8, true)
    reserveFormatAreas(size, reserved)
    placeDataBits(size, allCodewords, grid, reserved)
    writeFormatInfo(size, FORMAT_BITS_L_MASK0, ::setModule)
    return QrMatrix(size, grid)
}

private fun buildDataCodewords(
    payload: ByteArray,
    capacity: Int,
): IntArray {
    val bits = mutableListOf<Int>()

    fun push(
        value: Int,
        count: Int,
    ) {
        for (i in count - 1 downTo 0) bits.add((value ushr i) and 1)
    }
    push(0b0100, 4) // Byte mode indicator
    push(payload.size, 8)
    for (b in payload) push(b.toInt() and 0xFF, 8)
    val maxBits = capacity * 8
    val terminator = minOf(4, maxBits - bits.size)
    repeat(terminator) { bits.add(0) }
    while (bits.size % 8 != 0) bits.add(0)
    val out = IntArray(capacity)
    var index = 0
    for (i in bits.indices step 8) {
        var v = 0
        for (j in 0 until 8) v = (v shl 1) or bits[i + j]
        out[index++] = v
    }
    val pads = intArrayOf(0xEC, 0x11)
    var padIndex = 0
    while (index < capacity) {
        out[index++] = pads[padIndex and 1]
        padIndex++
    }
    return out
}

private fun reedSolomon(
    data: IntArray,
    ecCount: Int,
): IntArray {
    val gen = rsGenerator(ecCount)
    val rem = IntArray(ecCount)
    for (d in data) {
        val factor = d xor rem[0]
        for (i in 0 until ecCount - 1) rem[i] = rem[i + 1]
        rem[ecCount - 1] = 0
        if (factor != 0) {
            for (i in 0 until ecCount) {
                rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
            }
        }
    }
    return rem
}

private fun rsGenerator(degree: Int): IntArray {
    var poly = intArrayOf(1)
    var root = 1
    repeat(degree) {
        val next = IntArray(poly.size + 1)
        for (i in poly.indices) {
            next[i] = next[i] xor poly[i]
            next[i + 1] = next[i + 1] xor gfMul(poly[i], root)
        }
        poly = next
        root = gfMul(root, 2)
    }
    return poly
}

private fun gfMul(
    a: Int,
    b: Int,
): Int {
    var x = a
    var y = b
    var out = 0
    while (y != 0) {
        if ((y and 1) != 0) out = out xor x
        val high = (x and 0x80) != 0
        x = (x shl 1) and 0xFF
        if (high) x = x xor 0x1D
        y = y ushr 1
    }
    return out
}

private fun placeFinder(
    size: Int,
    left: Int,
    top: Int,
    set: (Int, Int, Boolean, Boolean) -> Unit,
) {
    for (dy in -1..7) {
        for (dx in -1..7) {
            val x = left + dx
            val y = top + dy
            if (x !in 0 until size || y !in 0 until size) continue
            val dark =
                dx in 0..6 &&
                    dy in 0..6 &&
                    (dx == 0 || dx == 6 || dy == 0 || dy == 6 || (dx in 2..4 && dy in 2..4))
            set(x, y, dark, true)
        }
    }
}

private fun placeAlignment(
    cx: Int,
    cy: Int,
    set: (Int, Int, Boolean, Boolean) -> Unit,
) {
    for (dy in -2..2) {
        for (dx in -2..2) {
            val dark = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1
            set(cx + dx, cy + dy, dark, true)
        }
    }
}

private fun reserveFormatAreas(
    size: Int,
    reserved: BooleanArray,
) {
    for (i in 0..8) {
        reserved[8 * size + i] = true
        reserved[i * size + 8] = true
    }
    for (i in 0..7) {
        reserved[8 * size + (size - 1 - i)] = true
        reserved[(size - 1 - i) * size + 8] = true
    }
}

private fun placeDataBits(
    size: Int,
    codewords: IntArray,
    grid: BooleanArray,
    reserved: BooleanArray,
) {
    var bitIndex = 0
    val totalBits = codewords.size * 8
    var up = true
    var col = size - 1
    while (col > 0) {
        if (col == 6) col--
        for (step in 0 until size) {
            val y = if (up) size - 1 - step else step
            for (dx in 0..1) {
                val x = col - dx
                if (reserved[y * size + x]) continue
                val bit =
                    if (bitIndex < totalBits) {
                        ((codewords[bitIndex ushr 3] ushr (7 - (bitIndex and 7))) and 1) == 1
                    } else {
                        false
                    }
                bitIndex++
                // Mask 0: invert when (x + y) % 2 == 0.
                grid[y * size + x] = if ((x + y) % 2 == 0) !bit else bit
            }
        }
        col -= 2
        up = !up
    }
}

private fun writeFormatInfo(
    size: Int,
    bits: Int,
    set: (Int, Int, Boolean, Boolean) -> Unit,
) {
    val coords1 =
        arrayOf(
            0 to 8,
            1 to 8,
            2 to 8,
            3 to 8,
            4 to 8,
            5 to 8,
            7 to 8,
            8 to 8,
            8 to 7,
            8 to 5,
            8 to 4,
            8 to 3,
            8 to 2,
            8 to 1,
            8 to 0,
        )
    val coords2 =
        arrayOf(
            8 to (size - 1),
            8 to (size - 2),
            8 to (size - 3),
            8 to (size - 4),
            8 to (size - 5),
            8 to (size - 6),
            8 to (size - 7),
            (size - 8) to 8,
            (size - 7) to 8,
            (size - 6) to 8,
            (size - 5) to 8,
            (size - 4) to 8,
            (size - 3) to 8,
            (size - 2) to 8,
            (size - 1) to 8,
        )
    for (i in 0 until 15) {
        val dark = ((bits ushr (14 - i)) and 1) == 1
        set(coords1[i].first, coords1[i].second, dark, true)
        set(coords2[i].first, coords2[i].second, dark, true)
    }
}
