package com.dongdong.unlock

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaBucketsTest {
    private fun clip(name: String, width: Int, height: Int) = MediaClip(
        title = name,
        system = "gba",
        cover = File("/media/$name.png"),
        logo = null,
        source = "covers",
        width = width,
        height = height,
    )

    @Test
    fun fallsBackToFourByThreeWhenTheCoverWasNeverMeasured() {
        // Snapshots written before 027 decode with 0/0; they must still land in a sane bucket.
        assertEquals(4f / 3f, MediaBuckets.ratioOf(clip("old", 0, 0)), 0.0001f)
        assertEquals(16f / 9f, MediaBuckets.ratioOf(clip("new", 1280, 720)), 0.0001f)
    }

    @Test
    fun groupsRatiosWithinFivePercent() {
        val clips = listOf(
            clip("wide1", 1280, 720),
            clip("wide2", 1920, 1080), // same 1.777, different pixel size
            clip("wide3", 2560, 1440),
            clip("tall1", 720, 480),
            clip("tall2", 736, 490), // 1.502 - within 5% of 1.5
            clip("tall3", 320, 213),
            clip("tall4", 640, 427),
            clip("odd", 512, 512), // a lone square: under MIN_CLUSTER, so it is a leftover
        )
        val buckets = MediaBuckets.bucketize(clips)
        assertEquals(3, buckets.size)
        // Widest first, then the leftover bucket pinned last with ratio 0.
        assertEquals(16f / 9f, buckets[0].ratio, 0.01f)
        assertEquals(3, buckets[0].clips.size)
        assertEquals(1.5f, buckets[1].ratio, 0.01f)
        assertEquals(4, buckets[1].clips.size)
        assertEquals(0f, buckets[2].ratio, 0.0001f)
        assertEquals(1, buckets[2].clips.size)
    }

    @Test
    fun splitsEachBucketIntoThreeToFiveClipRunsAndKeepsEveryClipOnce() {
        val clips = (1..12).map { clip("wide$it", 1280, 720) } +
            (1..7).map { clip("tall$it", 720, 480) }
        val segments = MediaBuckets.segments(clips, Random(7))
        // A bucket whose size is not a multiple of 3..5 leaves one short tail run per bucket;
        // everything else must stay inside the 3..5 window.
        assertTrue(segments.count { it.size < 3 } <= 2)
        segments.forEach { segment -> assertTrue(segment.size in 1..5) }
        val flat = segments.flatten()
        assertEquals(clips.size, flat.size)
        assertEquals(clips.toSet(), flat.toSet())
    }

    @Test
    fun everyRunButTheLastSharesOneRatio() {
        val clips = (1..11).map { clip("wide$it", 1280, 720) } +
            (1..10).map { clip("tall$it", 720, 480) }
        val order = MediaBuckets.order(clips, Random(3))
        assertEquals(clips.size, order.size)
        // Walking the ordered list, the ratio changes exactly once (16:9 -> 4:3).
        var changes = 0
        order.zipWithNext { a, b ->
            if (MediaBuckets.ratioOf(a) != MediaBuckets.ratioOf(b)) changes++
        }
        assertEquals(1, changes)
    }

    @Test
    fun labelsReadLikeTheCommonRatios() {
        assertEquals("16:9", MediaBuckets.label(clip("a", 1280, 720)))
        assertEquals("3:2", MediaBuckets.label(clip("b", 720, 480))) // GBA screenshots are 3:2
        assertEquals("4:3", MediaBuckets.label(clip("b2", 640, 480)))
        assertEquals("1:1", MediaBuckets.label(clip("c", 512, 512)))
    }
}