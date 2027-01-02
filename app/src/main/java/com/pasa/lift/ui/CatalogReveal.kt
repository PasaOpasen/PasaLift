package com.pasa.lift.ui

object CatalogReveal {
    /**
     * На сколько пикселей сдвинуть список, чтобы раскрытая карточка поместилась.
     * 0 — карточка уже видна целиком, список не двигается.
     * Положительное значение прокручивает список вниз.
     */
    fun scrollDeltaPx(
        itemOffset: Int,
        itemSize: Int,
        viewportStart: Int,
        viewportEnd: Int,
    ): Int {
        val viewportSize = viewportEnd - viewportStart
        if (viewportSize <= 0 || itemSize <= 0) return 0
        val itemEnd = itemOffset + itemSize
        if (itemOffset >= viewportStart && itemEnd <= viewportEnd) return 0
        if (itemSize >= viewportSize) return itemOffset - viewportStart
        if (itemOffset < viewportStart) return itemOffset - viewportStart
        if (itemEnd > viewportEnd) {
            val needed = itemEnd - viewportEnd
            val keepTop = itemOffset - viewportStart
            return minOf(needed, keepTop)
        }
        return 0
    }
}
