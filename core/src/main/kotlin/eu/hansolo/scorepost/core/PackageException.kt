package eu.hansolo.scorepost.core

class PackageException(val reason: Reason, cause: Throwable? = null) : Exception(reason.message, cause) {
    enum class Reason(val message: String) {
        NOT_A_PACKAGE("This file is not a ScorePost package."),
        DAMAGED("The package is damaged or incomplete."),
        NEWER_FORMAT("This package was made by a newer version of ScorePost. Update the app first.")
    }
}
