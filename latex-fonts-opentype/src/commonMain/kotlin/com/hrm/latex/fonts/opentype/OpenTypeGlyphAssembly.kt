/*
 * Copyright (c) 2026 huarangmeng
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.hrm.latex.fonts.opentype

/** 保留 MATH part 顺序；origins 为沿拼装轴递增的设计单位，方向由绘制方决定。 */
internal class OpenTypeGlyphAssemblyPlan(
    val parts: List<OpenTypeMathGlyphPart>,
    val origins: DoubleArray,
)

/** 仅规划设计单位，不解析轮廓、不缩放字形；非法连接或资源预算不足时使用调用方回退。 */
internal fun planGlyphAssembly(
    assembly: OpenTypeMathGlyphAssembly,
    minConnectorOverlap: Int,
    minimumAdvance: Double,
): OpenTypeGlyphAssemblyPlan? {
    val parts = assembly.parts
    if (!minimumAdvance.isFinite() || minimumAdvance < 0.0 || minConnectorOverlap < 0 ||
        parts.isEmpty() || parts.size > MAX_ASSEMBLY_PARTS || parts.any {
            it.fullAdvance < 0 || it.startConnectorLength < 0 || it.endConnectorLength < 0
        }
    ) return null
    val extenderCount = parts.count { it.isExtender }
    val fixedCount = parts.size - extenderCount
    val growthPerRepeat = parts.filter { it.isExtender }.sumOf { it.fullAdvance.toDouble() - minConnectorOverlap }
    var budget = ASSEMBLY_PART_BUDGET
    for (repeats in 0..MAX_EXTENDER_REPEATS) {
        val count = fixedCount + extenderCount * repeats
        if (count > MAX_ASSEMBLY_PARTS || parts.size + count > budget) return null
        budget -= parts.size + count
        if (count == 0) continue
        val expanded = ArrayList<OpenTypeMathGlyphPart>(count)
        for (part in parts) repeat(if (part.isExtender) repeats else 1) { expanded.add(part) }
        val maxOverlaps = IntArray(count - 1)
        val fullAdvance = expanded.sumOf { it.fullAdvance.toDouble() }
        var shortestAdvance = fullAdvance
        val maximumAdvance = fullAdvance - minConnectorOverlap.toDouble() * (count - 1)
        var valid = true
        for (index in maxOverlaps.indices) {
            val previous = expanded[index]
            val next = expanded[index + 1]
            // connector 可以超出自身 advance；限制实际重叠，避免相邻 part 倒退或反向覆盖。
            val overlap = minOf(
                previous.endConnectorLength, next.startConnectorLength,
                minOf(previous.fullAdvance, next.fullAdvance)
            )
            if (overlap < minConnectorOverlap) {
                valid = false
                break
            }
            maxOverlaps[index] = overlap
            shortestAdvance -= overlap
        }
        if (!valid) {
            // repeat=0 的直接连接可能无效，而插入 extender 后的连接有效。
            if (repeats == 0 && extenderCount > 0) continue
            return null
        }
        if (maximumAdvance < minimumAdvance) {
            if (extenderCount == 0 || repeats > 0 && growthPerRepeat <= 0.0) return null
            continue
        }
        val overlapRange = maximumAdvance - shortestAdvance
        val compression = if (overlapRange == 0.0 || minimumAdvance <= shortestAdvance) 1.0 else {
            // 留出双精度舍入余量，避免均匀重叠后略低于目标长度。
            ((maximumAdvance - minimumAdvance) / overlapRange).coerceIn(0.0, 1.0) * (1.0 - 1e-12)
        }
        val origins = DoubleArray(count)
        for (index in maxOverlaps.indices) {
            val overlap = minConnectorOverlap + (maxOverlaps[index] - minConnectorOverlap) * compression
            origins[index + 1] = origins[index] + expanded[index].fullAdvance - overlap
        }
        return OpenTypeGlyphAssemblyPlan(expanded, origins)
    }
    return null
}

private const val MAX_EXTENDER_REPEATS = 1024
private const val MAX_ASSEMBLY_PARTS = 4096
private const val ASSEMBLY_PART_BUDGET = 1_048_576
