package com.example.core

import com.google.firebase.auth.FirebaseUser

object AppConstants {
    // Verified owner account allowed to access the Owner Dashboard & publish live notes.
    // Server-side access is enforced independently in firestore.rules via email_verified + email.
    const val OWNER_EMAIL = "qwe13271630@gmail.com"

    const val COLLECTION_OWNER_NOTES = "owner_notes"
    const val COLLECTION_USERS = "users"
    const val SUBCOLLECTION_SAVED_CONSULTATIONS = "saved_consultations"

    const val NOTE_TITLE_MAX = 120
    const val NOTE_BODY_MAX = 3000
    const val ATTACHMENT_URL_MAX = 500
    const val ATTACHMENT_LABEL_MAX = 80
    const val CONSULTATION_QUERY_MAX = 3000
    const val CONSULTATION_ANSWER_MAX = 12000

    const val PRIMARY_AI_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_AI_MODEL = "gemini-3.5-flash-lite"
    const val PRIMARY_TIMEOUT_MS = 25_000L
    const val FALLBACK_TIMEOUT_MS = 35_000L
}

fun FirebaseUser?.isVerifiedOwner(): Boolean {
    if (this == null) return false
    return isEmailVerified && email.equals(AppConstants.OWNER_EMAIL, ignoreCase = true)
}
