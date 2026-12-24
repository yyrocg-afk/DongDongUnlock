package com.dongdong.unlock

import kotlin.random.Random

/**
 * 1.7.3 (027): play order for the still carousel.
 *
 * The library mixes 4:3 console screenshots with 16:9 arcade art and the odd square box cover;
 * walking it in scan order made every step a re-composition of the letterbox. The carousel now
 * plays one aspect ratio at a time: clips are clustered within [RATIO_TOLERANCE] of each other,
 * every cluster becomes a run of [SEGMENT_MIN]..[SEGMENT_MAX] clips, and the runs are played one
 * after another. Tiny clusters (fewer than [MIN_CLUSTER]) are played together at the very end so
 * they cannot break a long same-ratio run.
 *
 * Every number lives here on purpose: 027 deliberately has no advanced setting.
 */
internal object MediaBuckets {
    /** Relative width/height difference that still counts as the same shape. */
    const val RATIO_TOLERANCE = 0.05f

    /** A cluster smaller than this is not worth a run of its own. */
    const val MIN_CLUSTER = 3

    const val SEGMENT_MIN = 3
    const val SEGMENT_MAX = 5

    /** Entries scanned before 027 (or a cover that cannot be measured) play as 4:3. */
    const val FALLBACK_WIDTH = 4
    const val FALLBACK_HEIGHT = 3

    data class Bucket(val ratio: Float, val clips: List<MediaClip>)

    fun ratioOf(clip: MediaClip): Float {
        val width = clip.width.takeIf { it > 0 } ?: FALLBACK_WIDTH
        val height = clip.height.takeIf { it > 0 } ?: FALLBACK_HEIGHT
        return width.toFloat() / height.toFloat()
    }

    /**
     * Groups into aspect-ratio buckets, widest first, the leftovers last.
     *
     * Clusters smaller than [MIN_CLUSTER] are merged into one trailing bucket with [ratio] 0, so
     * the caller can put them at the end without another decision.
     */
    fun bucketize(clips: List<MediaClip>): List<Bucket> {
        val clusters = ArrayList<MutableList<MediaClip>>()
        val ratios = ArrayList<Float>()
        clips.forEach { clip ->
            val ratio = ratioOf(clip)
            val index = ratios.indexOfFirst { existing ->
                kotlin.math.abs(existing - ratio) / existing <= RATIO_TOLERANCE
            }
            if (index >= 0) {
                clusters[index].add(clip)
            } else {
                ratios.add(ratio)
                clusters.add(mutableListOf(clip))
            }
        }
        val buckets = ArrayList<Bucket>()
        val leftovers = ArrayList<MediaClip>()
        clusters.forEachIndexed { index, cluster ->
            if (cluster.size < MIN_CLUSTER) leftovers.addAll(cluster)
            else buckets.add(Bucket(ratios[index], cluster))
        }
        buckets.sortByDescending { it.ratio }
        if (leftovers.isNotEmpty()) buckets.add(Bucket(0f, leftovers))
        return buckets
    }

    /**
     * Splits every bucket into shuffled runs of [SEGMENT_MIN]..[SEGMENT_MAX] clips and puts the
     * leftover bucket last. A short final run is allowed on purpose: stopping at exactly 3 would
     * drop the tail of a 578-clip arcade bucket.
     */
    fun segments(clips: List<MediaClip>, random: Random = Random.Default): List<List<MediaClip>> {
        val result = ArrayList<List<MediaClip>>()
        bucketize(clips).forEach { bucket ->
            val shuffled = bucket.clips.shuffled(random)
            if (bucket.ratio <= 0f) {
                // 1..2 clips at the very end; an empty bucket never appears here.
                result.add(shuffled)
                return@forEach
            }
            var index = 0
            while (index < shuffled.size) {
                val size = (SEGMENT_MIN + random.nextInt(SEGMENT_MAX - SEGMENT_MIN + 1))
                    .coerceAtMost(shuffled.size - index)
                result.add(shuffled.subList(index, index + size))
                index += size
            }
        }
        return result
    }

    /** Flattened play order: same-ratio runs back to back, leftovers last. */
    fun order(clips: List<MediaClip>, random: Random = Random.Default): List<MediaClip> =
        segments(clips, random).flatten()

    /** Compact "16:9x312,4:3x180,otherx2" summary for the carousel log. */
    fun bucketsSummary(clips: List<MediaClip>): String =
        bucketize(clips).joinToString(",") { bucket ->
            (if (bucket.ratio <= 0f) "other" else format(bucket.ratio)) + "x" + bucket.clips.size
        }

    /** Ratio label for the carousel log, e.g. 16:9 / 4:3 / 1:1. */
    fun label(clip: MediaClip): String =
        format(ratioOf(clip))

    fun format(ratio: Float): String {
        val parts = prettyRatios.minByOrNull { candidate ->
            kotlin.math.abs(candidate.first.toFloat() / candidate.second.toFloat() - ratio)
        }
        return if (parts == null) String.format(java.util.Locale.US, "%.2f", ratio)
        else parts.first.toString() + ":" + parts.second
    }

    private val prettyRatios = listOf(
        16 to 9,
        16 to 10,
        3 to 2,
        4 to 3,
        5 to 4,
        1 to 1,
        3 to 4,
    )
}