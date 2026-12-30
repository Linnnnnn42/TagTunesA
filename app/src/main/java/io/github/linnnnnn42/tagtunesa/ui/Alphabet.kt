package io.github.linnnnnn42.tagtunesa.ui

import android.icu.text.AlphabeticIndex
import android.icu.text.Collator
import android.icu.util.ULocale
import io.github.linnnnnn42.tagtunesa.domain.PresetIndex

/** A to Z for names, Chinese ones by the pinyin of their first character (ICU). */
object Alphabet {
    private val locale = ULocale.SIMPLIFIED_CHINESE
    private val index = AlphabeticIndex<Any>(locale).buildImmutableIndex()

    // Frozen: more than one thread sorts with it.
    private val collator = Collator.getInstance(locale).freeze()

    /** The letter of the A to Z bar [name] is under, or [PresetIndex.OTHER]. */
    fun letterOf(name: String): String {
        val bucket = index.getBucket(index.getBucketIndex(name.trim()))
        val label = bucket.label.uppercase()
        val isLetter = bucket.labelType == AlphabeticIndex.Bucket.LabelType.NORMAL &&
            label.length == 1 && label[0] in 'A'..'Z'
        return if (isLetter) label else PresetIndex.OTHER
    }

    /** The order of [T]s under the same letter. */
    fun <T> byName(name: (T) -> String): Comparator<T> = Comparator { a, b -> collator.compare(name(a), name(b)) }
}
