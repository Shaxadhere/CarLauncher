package com.carlauncher.ct200h

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** User settings, observable by the UI and saved immediately. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private val country = Locale.getDefault().country

    var name by mutableStateOf(sp.getString("name", "Shehzad")!!); private set
    var mph by mutableStateOf(sp.getBoolean("mph", country in setOf("US", "GB"))); private set
    var fahrenheit by mutableStateOf(sp.getBoolean("f", country == "US")); private set
    var clock24 by mutableStateOf(sp.getBoolean("h24", false)); private set
    var speedAlert by mutableStateOf(sp.getInt("alert", if (sp.getBoolean("mph", country in setOf("US", "GB"))) 75 else 120)); private set // in display units, 0 = off
    var autoNight by mutableStateOf(sp.getBoolean("autoNight", false)); private set
    var autoOpen by mutableStateOf(sp.getBoolean("autoOpen", true)); private set
    var welcome by mutableStateOf(sp.getBoolean("welcome", true)); private set
    var speak by mutableStateOf(sp.getBoolean("speak", true)); private set
    var parkedMinutes by mutableStateOf(sp.getInt("parked", 10)); private set
    var resumeMusic by mutableStateOf(sp.getBoolean("resumeMusic", false)); private set
    var voiceStarts by mutableStateOf(sp.getBoolean("voiceStarts", false)); private set
    var mood by mutableStateOf(Mood.entries.find { it.name == sp.getString("mood", null) } ?: Mood.FUNNY); private set
    var saySpeed by mutableStateOf(sp.getBoolean("saySpeed", true)); private set
    var sayLights by mutableStateOf(sp.getBoolean("sayLights", true)); private set
    var sayTurns by mutableStateOf(sp.getBoolean("sayTurns", true)); private set
    var sayFuel by mutableStateOf(sp.getBoolean("sayFuel", true)); private set
    var tank by mutableStateOf(sp.getFloat("tank", 45f)); private set // litres; 45 is the CT 200h
    var fuelUnit by mutableStateOf(FuelUnit.entries.find { it.name == sp.getString("fuelUnit", null) } ?: FuelUnit.KM_L); private set
    var voiceWay by mutableStateOf(VoiceWay.entries.find { it.name == sp.getString("voiceWay", null) } ?: VoiceWay.GUIDANCE); private set
    /** Which light signals have been seen on and off, see [LightVote]. */
    var lightsSeen: Set<String> = sp.getStringSet("lightsSeen", emptySet())!!.toSet(); private set
    /** OBD adapter: a Bluetooth address or "wifi:host:port". */
    var obd by mutableStateOf(sp.getString("obd", null)); private set
    var lightSignal by mutableStateOf(sp.getString("lightSignal", null)); private set
    var dock by mutableStateOf(DockList.parse(sp.getString("dock", null))); private set
    var slots by mutableStateOf(Slot.entries.associateWith { sp.getString("slot_${it.name}", null) }); private set

    fun updateName(v: String) { name = v.take(14); sp.edit().putString("name", name).apply() }
    fun updateMph(v: Boolean) {
        if (v != mph && speedAlert > 0) updateSpeedAlert(Math.round(speedAlert * (if (v) 0.621371 else 1.609344) / 5).toInt() * 5)
        mph = v; sp.edit().putBoolean("mph", v).apply()
    }
    fun updateFahrenheit(v: Boolean) { fahrenheit = v; sp.edit().putBoolean("f", v).apply() }
    fun updateClock24(v: Boolean) { clock24 = v; sp.edit().putBoolean("h24", v).apply() }
    fun updateSpeedAlert(v: Int) { speedAlert = v.coerceIn(0, 240); sp.edit().putInt("alert", speedAlert).apply() }
    fun updateAutoNight(v: Boolean) { autoNight = v; sp.edit().putBoolean("autoNight", v).apply() }
    fun updateAutoOpen(v: Boolean) { autoOpen = v; sp.edit().putBoolean("autoOpen", v).apply() }
    fun updateWelcome(v: Boolean) { welcome = v; sp.edit().putBoolean("welcome", v).apply() }
    fun updateSpeak(v: Boolean) { speak = v; sp.edit().putBoolean("speak", v).apply() }
    fun updateParkedMinutes(v: Int) { parkedMinutes = v.coerceIn(5, 120); sp.edit().putInt("parked", parkedMinutes).apply() }
    fun updateResumeMusic(v: Boolean) { resumeMusic = v; sp.edit().putBoolean("resumeMusic", v).apply() }
    fun updateVoiceStarts(v: Boolean) { voiceStarts = v; sp.edit().putBoolean("voiceStarts", v).apply() }
    fun updateMood(v: Mood) { mood = v; sp.edit().putString("mood", v.name).apply() }
    fun updateSaySpeed(v: Boolean) { saySpeed = v; sp.edit().putBoolean("saySpeed", v).apply() }
    fun updateSayLights(v: Boolean) { sayLights = v; sp.edit().putBoolean("sayLights", v).apply() }
    fun updateSayTurns(v: Boolean) { sayTurns = v; sp.edit().putBoolean("sayTurns", v).apply() }
    fun updateSayFuel(v: Boolean) { sayFuel = v; sp.edit().putBoolean("sayFuel", v).apply() }
    fun updateTank(v: Float) { tank = v.coerceIn(20f, 120f); sp.edit().putFloat("tank", tank).apply() }
    fun updateFuelUnit(v: FuelUnit) { fuelUnit = v; sp.edit().putString("fuelUnit", v.name).apply() }
    fun updateVoiceWay(v: VoiceWay) { voiceWay = v; sp.edit().putString("voiceWay", v.name).apply() }
    fun updateLightsSeen(v: Set<String>) { if (v != lightsSeen) { lightsSeen = v; sp.edit().putStringSet("lightsSeen", v).apply() } }
    fun updateObd(v: String?) { obd = v; sp.edit().putString("obd", v).apply() }
    fun updateLightSignal(v: String?) { lightSignal = v; sp.edit().putString("lightSignal", v).apply() }
    fun updateDock(v: List<String>) { dock = v; sp.edit().putString("dock", v.joinToString("\n")).apply() }
    fun setSlot(slot: Slot, key: String?) { slots = slots + (slot to key); sp.edit().putString("slot_${slot.name}", key).apply() }
}
