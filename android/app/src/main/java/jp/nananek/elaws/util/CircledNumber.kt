package jp.nananek.elaws.util

/**
 * e-Gov の HTML が段落番号を補っている法令（憲法など、XML の ParagraphNum が
 * 空のもの）で、第2項以降の番号として使う。第1項は条文番号と同じ行なので
 * 呼び出さない。
 */
fun circledNumber(value: Int): String = when {
    value in 1..20 -> (0x2460 + value - 1).toChar().toString()
    value in 21..35 -> (0x3251 + value - 21).toChar().toString()
    value in 36..50 -> (0x32B1 + value - 36).toChar().toString()
    else -> "($value)"
}

/**
 * e-Gov の項番号は全角数字（例: ２）で入っているため、半角に直してから丸数字へ変換する。
 * 数値でない場合は元の文字列をそのまま返す。
 */
fun circledNumber(text: String): String {
    val value = normalizeDigits(text) ?: return text
    return circledNumber(value)
}

fun normalizeDigits(text: String): Int? {
    val builder = StringBuilder(text.length)
    for (char in text.trim()) {
        builder.append(
            when (char) {
                in '０'..'９' -> '0' + (char - '０')
                else -> char
            },
        )
    }
    return builder.toString().toIntOrNull()
}
