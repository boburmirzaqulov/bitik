package android.database

/**
 * What the SQLite driver of the tests throws. The class in the unit tests' android.jar is a stub that forgets its message, and with it
 * the number that tells a damaged file from a full disk.
 */
open class SQLException : RuntimeException {
    constructor() : super()
    constructor(error: String?) : super(error)
    constructor(error: String?, cause: Throwable?) : super(error, cause)
}
