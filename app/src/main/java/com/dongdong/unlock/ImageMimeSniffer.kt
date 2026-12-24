package com.dongdong.unlock

/** Identifies the image type from the leading magic bytes; used when a URI has no MIME. */
internal object ImageMimeSniffer {
    fun sniff(bytes: ByteArray): String? {
        fun at(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
        if (at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47) return "image/png"
        if (at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF) return "image/jpeg"
        if (at(0) == 0x47 && at(1) == 0x49 && at(2) == 0x46) return "image/gif"
        if (at(0) == 0x52 && at(1) == 0x49 && at(2) == 0x46 && at(3) == 0x46 &&
            at(8) == 0x57 && at(9) == 0x45 && at(10) == 0x42 && at(11) == 0x50
        ) return "image/webp"
        if (at(0) == 0x42 && at(1) == 0x4D) return "image/bmp"
        return null
    }
}