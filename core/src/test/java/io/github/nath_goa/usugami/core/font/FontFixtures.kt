package io.github.nath_goa.usugami.core.font

import java.io.ByteArrayOutputStream

internal fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

/** A whole number as dictionaries and outlines write it: in the fewest bytes, or ([wide], dictionaries only) in five. */
internal fun cffNumber(value: Int, wide: Boolean = false): ByteArray = when {
    wide -> bytes(29, value shr 24, value shr 16, value shr 8, value)
    value in -107..107 -> bytes(value + 139)
    value in 108..1131 -> bytes(((value - 108) shr 8) + 247, value - 108)
    value in -1131..-108 -> bytes(((-value - 108) shr 8) + 251, -value - 108)
    else -> bytes(28, value shr 8, value)
}

/** An INDEX of [items], its places written in two bytes each. */
internal fun cffIndex(items: List<ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(bytes(items.size shr 8, items.size))
    if (items.isEmpty()) return out.toByteArray()
    out.write(2)
    var at = 1
    for (i in 0..items.size) {
        out.write(bytes(at shr 8, at))
        if (i < items.size) at += items[i].size
    }
    items.forEach(out::write)
    return out.toByteArray()
}

internal fun text(b: ByteArray) = String(b, Charsets.ISO_8859_1)
internal fun latin(s: String) = s.toByteArray(Charsets.ISO_8859_1)

/** The format's way of hiding bytes, here written out on its own: each byte mixed with a key that the bytes before it turn. */
internal fun encrypt(plain: ByteArray, key: Int): ByteArray {
    var r = key
    return ByteArray(plain.size) { i ->
        val c = (plain[i].toInt() and 0xFF) xor (r shr 8)
        r = ((c + r) * 52845 + 22719) and 0xFFFF
        c.toByte()
    }
}

/** A number of an outline: one byte for a small one. */
internal fun type1Number(value: Int) = bytes(value + 139)

internal fun readU16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
internal fun readU32(b: ByteArray, at: Int) = (readU16(b, at).toLong() shl 16) or readU16(b, at + 2).toLong()

internal class Writer {
    val out = ByteArrayOutputStream()
    fun w16(vararg values: Int) = values.forEach { out.write(it shr 8); out.write(it) }
    fun w32(vararg values: Long) = values.forEach { w16((it shr 16).toInt() and 0xFFFF, it.toInt() and 0xFFFF) }
    fun bytes(): ByteArray = out.toByteArray()
}

/** A simple glyph: one contour, then [size] - 10 bytes of made-up outline marked with [mark]. */
internal fun simple(size: Int, mark: Int) = ByteArray(size).also {
    it[1] = 1
    for (i in 10 until size) it[i] = mark.toByte()
}

// Character map subtables, each mapping [chars] (character to glyph) one by one.
internal fun format0(chars: Map<Int, Int>) = Writer().apply {
    w16(0, 262, 0)
    for (c in 0 until 256) out.write(chars[c] ?: 0)
}.bytes()

internal fun format4(chars: Map<Int, Int>) = Writer().apply {
    val segments = chars.entries.map { it.key to it.value }.sortedBy { it.first } + (0xFFFF to 0)
    w16(4, 16 + segments.size * 8, 0, segments.size * 2, 0, 0, 0)
    segments.forEach { w16(it.first) }
    w16(0)
    segments.forEach { w16(it.first) }
    segments.forEach { (c, g) -> w16(if (c == 0xFFFF) 1 else (g - c) and 0xFFFF) }
    segments.forEach { _ -> w16(0) }
}.bytes()

/** A font file with [tables], with their checksums. */
internal fun sfnt(tables: Map<String, ByteArray>, placed: List<String>? = null, version: Long = 0x00010000L): ByteArray {
    val tags = tables.keys.sorted()
    val out = ByteArray(12 + 16 * tags.size + tags.sumOf { (tables.getValue(it).size + 3) / 4 * 4 })
    fun put32(at: Int, v: Long) {
        for (k in 0 until 4) out[at + k] = (v shr (24 - 8 * k)).toByte()
    }
    put32(0, version)
    out[5] = tags.size.toByte()
    // Listed by tag, placed in the order [placed] gives, or by tag too.
    val offsets = HashMap<String, Int>()
    var offset = 12 + 16 * tags.size
    for (tag in placed ?: tags) {
        offsets[tag] = offset
        offset += (tables.getValue(tag).size + 3) / 4 * 4
    }
    var headAt = -1
    tags.forEachIndexed { i, tag ->
        val data = tables.getValue(tag)
        val at = offsets.getValue(tag)
        for (k in 0 until 4) out[12 + i * 16 + k] = tag[k].code.toByte()
        put32(12 + i * 16 + 4, TrueTypeSubset.checksum(data, 0, data.size))
        put32(12 + i * 16 + 8, at.toLong())
        put32(12 + i * 16 + 12, data.size.toLong())
        data.copyInto(out, at)
        if (tag == "head") headAt = at
    }
    if (headAt >= 0) put32(headAt + 8, (0xB1B0AFBAL - TrueTypeSubset.checksum(out, 0, out.size)) and 0xFFFFFFFFL)
    return out
}

internal fun outlinesFrom(t: Map<String, ByteArray>): List<ByteArray> {
    val long = readU16(t.getValue("head"), 50) == 1
    val loca = t.getValue("loca")
    val glyf = t.getValue("glyf")
    val count = readU16(t.getValue("maxp"), 4)
    val offsets = (0..count).map { if (long) readU32(loca, it * 4).toInt() else readU16(loca, it * 2) * 2 }
    return (0 until count).map { glyf.copyOfRange(offsets[it], offsets[it + 1]) }
}
