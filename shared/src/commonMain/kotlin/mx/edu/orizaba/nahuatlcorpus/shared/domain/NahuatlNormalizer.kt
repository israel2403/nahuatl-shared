package mx.edu.orizaba.nahuatlcorpus.shared.domain

/** Canonicalizes text used for duplicate-expression matching without removing diacritics. */
public object NahuatlNormalizer {
    /**
     * Trims and collapses whitespace, lowercases using invariant Unicode rules, and normalizes
     * Latin U+0000–024F and U+1E00–1EFF with combining marks U+0300–036F. Other scripts are
     * lowercased but are outside the supported NFC repertoire.
     */
    public fun normalize(text: String): String {
        // Canonicalize first so casing sees equivalent input, then compose any marks
        // produced by lowercase (for example U+0130).
        val lower = compose(text).lowercase()
        val compact = buildString {
            var space = false
            for (char in lower) {
                if (char.isWhitespace()) {
                    space = isNotEmpty()
                } else {
                    if (space) append(' ')
                    append(char)
                    space = false
                }
            }
        }
        return compose(compact)
    }

    private fun compose(text: String): String {
        val points = ArrayList<Int>(text.length)
        fun decompose(point: Int) {
            val index = find(nfcDecompositions, 3, point)
            if (index >= 0) {
                decompose(nfcDecompositions[index + 1])
                nfcDecompositions[index + 2].takeIf { it != 0 }?.let(::decompose)
                return
            }
            val rank = combiningClass(point)
            var position = points.size
            if (rank != 0) {
                while (position > 0 && combiningClass(points[position - 1]) > rank) position--
            }
            points.add(position, point)
        }
        text.forEach { decompose(it.code) }

        val output = StringBuilder(points.size)
        var starter = -1
        var previousClass = 0
        for (point in points) {
            val rank = combiningClass(point)
            val combined = if (starter >= 0 && (previousClass == 0 || previousClass < rank)) {
                composition(output[starter].code, point)
            } else null
            if (combined != null) {
                output[starter] = combined.toChar()
            } else {
                if (rank == 0) starter = output.length
                output.append(point.toChar())
                previousClass = rank
            }
        }
        return output.toString()
    }

    private fun combiningClass(point: Int): Int {
        val index = find(nfcClasses, 2, point)
        return if (index < 0) 0 else nfcClasses[index + 1]
    }

    private fun composition(first: Int, second: Int): Int? {
        val index = find(nfcCompositions, 3, first, second)
        return if (index < 0) null else nfcCompositions[index + 2]
    }

    private fun find(table: IntArray, stride: Int, first: Int, second: Int = -1): Int {
        var left = 0
        var right = table.size / stride
        while (left < right) {
            val middle = (left + right) / 2
            val index = middle * stride
            val order = table[index].compareTo(first).takeIf { it != 0 || second == -1 }
                ?: table[index + 1].compareTo(second)
            when {
                order < 0 -> left = middle + 1
                order > 0 -> right = middle
                else -> return index
            }
        }
        return -1
    }
}
