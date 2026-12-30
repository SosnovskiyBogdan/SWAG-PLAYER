package com.bogdash.engine

enum class Tuning(val bufferMs: Int, val preloadUs: Long, val budgetMiB: Int) {
    LIGHT(6000, 0, 4), NORMAL(12000, 2000000, 8), LARGE(18000, 5000000, 12);

    companion object {
        fun select(lowRam: Boolean, heapMiB: Int, physicalMiB: Long, saving: Boolean) = when {
            saving || lowRam || heapMiB <= 128 || physicalMiB < 3500 -> LIGHT
            heapMiB >= 256 && physicalMiB >= 7500 -> LARGE
            else -> NORMAL
        }
    }
}

fun restoredIndex(original: List<String>, permitted: Set<String>, index: Int): Pair<Int, Boolean>? {
    val kept = original.indices.filter { original[it] in permitted }
    if (kept.isEmpty()) return null
    val target = kept.firstOrNull { it >= index } ?: kept.first()
    return kept.indexOf(target) to (target == index)
}
