package com.example.authenticator.core.utils

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Lets screens that show a revealed secret force `FLAG_SECURE` even when the user
 * turned screenshot protection off.
 */
@Singleton
class SecureWindowController @Inject constructor() {
    private val requests = MutableStateFlow(0)
    private val _forced = MutableStateFlow(false)
    val forced: StateFlow<Boolean> = _forced.asStateFlow()

    fun acquire() {
        requests.update { it + 1 }
        _forced.value = requests.value > 0
    }

    fun release() {
        requests.update { (it - 1).coerceAtLeast(0) }
        _forced.value = requests.value > 0
    }
}
