package com.example.settings.domain

import com.example.settings.data.ProfileSettings

data class EffectiveProfile(
    val isComplete: Boolean,
    val sex: Sex?,
    val ageYears: Int?,
    val weightKg: Double?
)

/**
 * Gate helper to ensure sex, age, and weight are passed to calculations ONLY
 * when the profile is saved and has a non-null age.
 */
fun resolveEffectiveProfile(profile: ProfileSettings?, profileSaved: Boolean): EffectiveProfile {
    val isComplete = profileSaved && profile?.ageYears != null
    return EffectiveProfile(
        isComplete = isComplete,
        sex = if (isComplete) profile?.sex else null,
        ageYears = if (isComplete) profile?.ageYears else null,
        weightKg = if (isComplete) profile?.weightKg else null
    )
}
