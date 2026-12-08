package com.xguard.app.domain.model

enum class CameraCaptureMode {
    FRONT,
    BACK,
    BOTH;

    companion object {
        fun fromStorage(raw: String?): CameraCaptureMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FRONT
    }
}
