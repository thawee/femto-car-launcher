package io.github.seijikohara.femto.data.map.offline

import java.io.InputStream

/** Read up to [limit] bytes into [buffer], stopping early only at end of stream. */
internal fun InputStream.readUpTo(
    buffer: ByteArray,
    limit: Int = buffer.size,
): Int {
    var offset = 0
    while (offset < limit) {
        val read = read(buffer, offset, limit - offset)
        if (read == -1) break
        offset += read
    }
    return offset
}
