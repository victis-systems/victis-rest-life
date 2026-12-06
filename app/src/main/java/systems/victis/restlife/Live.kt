package systems.victis.restlife

/** Lets the open screen redraw when bed mode starts or stops. */
object Live {
    @Volatile var listener: (() -> Unit)? = null
    fun refresh() { listener?.invoke() }
}
