package com.xguard.app.service.alarm

import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import com.xguard.app.R

data class BuiltInAlarmSound(
    val id: String,
    @param:RawRes val rawResId: Int,
    @param:StringRes val titleResId: Int,
    @param:StringRes val descriptionResId: Int,
) {
    fun toUriString(packageName: String): String =
        "android.resource://$packageName/$rawResId"
}

object BuiltInAlarmSounds {
    val all: List<BuiltInAlarmSound> = listOf(
        BuiltInAlarmSound(
            id = "police_siren",
            rawResId = R.raw.alarm_01_police_siren,
            titleResId = R.string.alarm_sound_01_title,
            descriptionResId = R.string.alarm_sound_01_desc,
        ),
        BuiltInAlarmSound(
            id = "air_raid",
            rawResId = R.raw.alarm_02_air_raid,
            titleResId = R.string.alarm_sound_02_title,
            descriptionResId = R.string.alarm_sound_02_desc,
        ),
        BuiltInAlarmSound(
            id = "vault_alarm",
            rawResId = R.raw.alarm_03_vault_alarm,
            titleResId = R.string.alarm_sound_03_title,
            descriptionResId = R.string.alarm_sound_03_desc,
        ),
        BuiltInAlarmSound(
            id = "car_horn",
            rawResId = R.raw.alarm_04_car_horn,
            titleResId = R.string.alarm_sound_04_title,
            descriptionResId = R.string.alarm_sound_04_desc,
        ),
        BuiltInAlarmSound(
            id = "red_alert",
            rawResId = R.raw.alarm_05_red_alert,
            titleResId = R.string.alarm_sound_05_title,
            descriptionResId = R.string.alarm_sound_05_desc,
        ),
        BuiltInAlarmSound(
            id = "tactical_beep",
            rawResId = R.raw.alarm_06_tactical_beep,
            titleResId = R.string.alarm_sound_06_title,
            descriptionResId = R.string.alarm_sound_06_desc,
        ),
        BuiltInAlarmSound(
            id = "classic_bell",
            rawResId = R.raw.alarm_07_classic_bell,
            titleResId = R.string.alarm_sound_07_title,
            descriptionResId = R.string.alarm_sound_07_desc,
        ),
        BuiltInAlarmSound(
            id = "radar_breach",
            rawResId = R.raw.alarm_08_radar_breach,
            titleResId = R.string.alarm_sound_08_title,
            descriptionResId = R.string.alarm_sound_08_desc,
        ),
        BuiltInAlarmSound(
            id = "foghorn_warning",
            rawResId = R.raw.alarm_09_foghorn_warning,
            titleResId = R.string.alarm_sound_09_title,
            descriptionResId = R.string.alarm_sound_09_desc,
        ),
        BuiltInAlarmSound(
            id = "hi_lo_euro",
            rawResId = R.raw.alarm_10_hi_lo_euro,
            titleResId = R.string.alarm_sound_10_title,
            descriptionResId = R.string.alarm_sound_10_desc,
        ),
    )

    fun findByUri(context: Context, uri: String?): BuiltInAlarmSound? {
        if (uri.isNullOrBlank()) return null
        val pkg = context.packageName
        return all.firstOrNull { preset ->
            uri == preset.toUriString(pkg) ||
                uri.endsWith("/${preset.rawResId}")
        }
    }
}
