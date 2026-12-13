package et.addisreel.app

/** A contiguous fallback catalog needs no per-episode storage. */
internal class EpisodeNumbers(count: Int) : AbstractList<Int>(), java.util.RandomAccess {
    override val size = count.coerceAtLeast(0)
    override fun get(index: Int): Int {
        if (index !in indices) throw IndexOutOfBoundsException(index.toString())
        return index + 1
    }
    override fun contains(element: Int) = element in 1..size
    override fun indexOf(element: Int) = if (contains(element)) element - 1 else -1
    override fun lastIndexOf(element: Int) = indexOf(element)
    fun completed(watched: Set<String>) = watched.count { value ->
        val number = value.toIntOrNull()
        number != null && contains(number) && number.toString() == value
    }
}
