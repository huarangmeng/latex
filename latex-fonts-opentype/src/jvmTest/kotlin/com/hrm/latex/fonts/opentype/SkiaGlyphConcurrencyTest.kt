// Copyright (c) 2026 huarangmeng. SPDX-License-Identifier: MIT
package com.hrm.latex.fonts.opentype

import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class SkiaGlyphConcurrencyTest {
    @Test
    fun readersShareCachedPathsAndCanRaceWithClose() {
        val resource = "/composeResources/com.hrm.latex.fonts.opentype.tests/files/opentype-test-fonts/$stixFontFile"
        val bytes = assertNotNull(javaClass.getResourceAsStream(resource)).use { it.readBytes() }
        val font = OpenTypeMathFont(bytes)
        val id = font.glyphId('A'.code)
        val pool = Executors.newFixedThreadPool(4)
        try {
            assertNotNull(createOpenTypeGlyphSource(font)).use { source ->
                val runs = source as OpenTypeMathRunSource
                val start = CyclicBarrier(4)
                val readers = List(4) { index ->
                    pool.submit<OpenTypeGlyph> {
                        start.await(10, TimeUnit.SECONDS)
                        val first = assertNotNull(source.glyph(id, 40f))
                        assertNotNull(runs.prepareMathRun("ABC", 40f))
                        start.await(10, TimeUnit.SECONDS)
                        if (index == 0) source.close() else {
                            source.glyph(id, 48f)
                            runs.prepareMathRun("XYZ", 48f)
                        }
                        first
                    }
                }
                val glyphs = readers.map { it.get(20, TimeUnit.SECONDS) }
                glyphs.forEach { assertSame(glyphs.first(), it) }
                assertNull(source.glyph(id, 40f))
                assertNull(runs.prepareMathRun("ABC", 40f))
            }
        } finally {
            pool.shutdownNow()
        }
    }
}
