package `in`.goldenskaraoke.sankalp.ui

/** The account, language and separate online consent are fixed when the record button is pressed. */
internal class EnrollmentTake(
    val owner: String, val language: String, val share: Boolean, private val epoch: Long
) {
    fun current(
        account: String, selected: String, consent: Boolean, focused: Boolean, generation: Long, saved: Boolean
    ): Boolean = owner.isNotBlank() && owner == account && language == selected && share == consent &&
        // Committing the local profile invalidates previous command audio exactly once.
        focused && generation == (if (saved) epoch + 1 else epoch)
}
