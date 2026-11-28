package com.example.routines.domain

class RoutineNameDraft(
    initialText: String = "",
    private val saveAction: suspend (String) -> Unit
) {
    var text: String = initialText
        private set

    var error: RoutineNameError? = null
        private set

    fun onTextChanged(newText: String) {
        text = newText
        error = null
    }

    suspend fun trySave(existingNames: List<String>, currentSavedName: String?): Boolean {
        val validation = RoutineValidation.validateRoutineName(text, existingNames, currentSavedName)
        return when (validation) {
            is RoutineNameValidationResult.Valid -> {
                error = null
                saveAction(validation.trimmedName)
                true
            }
            is RoutineNameValidationResult.EmptyName -> {
                error = RoutineNameError.EMPTY
                false
            }
            is RoutineNameValidationResult.TooLong -> {
                error = RoutineNameError.TOO_LONG
                false
            }
            is RoutineNameValidationResult.DuplicateName -> {
                error = RoutineNameError.DUPLICATE
                false
            }
        }
    }

    suspend fun onLeave(existingNames: List<String>, currentSavedName: String?) {
        val validation = RoutineValidation.validateRoutineName(text, existingNames, currentSavedName)
        if (validation is RoutineNameValidationResult.Valid) {
            if (currentSavedName == null || validation.trimmedName != currentSavedName.trim()) {
                saveAction(validation.trimmedName)
            }
        }
        // If invalid on leave: do not save and do not block navigation. Discard draft so back never traps the user.
    }
}

class RoutineNoteDraft(
    initialText: String = "",
    private val saveAction: suspend (String?) -> Unit
) {
    var text: String = initialText
        private set

    fun onTextChanged(newText: String) {
        text = newText
    }

    suspend fun save() {
        val trimmed = text.trim()
        val toSave = if (trimmed.isEmpty()) null else trimmed
        saveAction(toSave)
    }

    suspend fun onLeave(currentSavedNote: String?) {
        val trimmed = text.trim()
        val toSave = if (trimmed.isEmpty()) null else trimmed
        if (toSave != currentSavedNote) {
            saveAction(toSave)
        }
    }
}
