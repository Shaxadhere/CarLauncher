package com.carlauncher.ct200h

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** How different head unit makers tell apps that the headlight wire is live. */
object LightKeys {
    class Key(val name: String, val needs: String? = null, val decode: (Int) -> Boolean?)

    /** Android system settings. [Key.needs] is a package that must exist, for names that could mean something else. */
    val SETTINGS = listOf(
        Key("car_mode") { if (it in 0..1) it == 1 else null },                              // FYT, Joying
        Key("Headlamp") { it != 0 },                                                        // XYAuto, Autochips
        Key("SETTING_SCREEN_ILL") { it != 0 },                                              // units with the LiteDash launcher
        Key("mcu_no_source_device_state") { it and 2 != 0 },                                // NWD: a set of input wires, bit 1 is the lights
        Key("show_mode", "com.chinatsp.ifly") { if (it in 0..1) it == 0 else null },        // Coagent, the other way round
    )
    const val QF_PROPERTY = "sys.qf.vehicle.headlight_state"
    const val QF_BROADCAST = "com.qf.action.headlight_state"
}

/**
 * Combines several possible light signals. A firmware can leave a signal stuck, so one that has been
 * seen both on and off beats the rest, and "off" is only believed from such a signal.
 */
class LightVote(seen: Set<String> = emptySet()) {
    /** "+name" was seen on, "-name" was seen off. */
    var seen = seen; private set
    val proven get() = seen.any { it[0] == '+' && "-${it.drop(1)}" in seen }

    fun lights(now: Map<String, Boolean>): Boolean? {
        for ((k, on) in now) seen = seen + (if (on) "+$k" else "-$k")
        val good = now.filterKeys { "+$it" in seen && "-$it" in seen }
        return if (good.isNotEmpty()) good.values.any { it } else if (now.values.any { it }) true else null
    }
}

fun Context.has(pkg: String) = runCatching { packageManager.getPackageInfo(pkg, 0) }.isSuccess

/** Values that the head unit's own software shares with every app. Only ever reads. */
class HeadUnit(private val context: Context) {
    val fyt = FytBus(context)
    private var qf: Boolean? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { qf = i.getBooleanExtra("extra_headlight_state", false) }
    }

    fun start() {
        ContextCompat.registerReceiver(context, receiver, IntentFilter(LightKeys.QF_BROADCAST), ContextCompat.RECEIVER_EXPORTED)
        fyt.connect()
    }

    private val usable by lazy { LightKeys.SETTINGS.filter { it.needs == null || context.has(it.needs) } }

    fun lightSignals(): Map<String, Boolean> = buildMap {
        for (k in usable) runCatching { Settings.System.getString(context.contentResolver, k.name) }.getOrNull()?.trim()?.toIntOrNull()?.let(k.decode)?.let { put(k.name, it) }
        fyt.values[FytBus.LIGHTS]?.let { if (it in 0..1) put("fyt", it == 1) }
        (qf ?: property(LightKeys.QF_PROPERTY)?.let { it == "true" })?.let { put("qf", it) }
    }

    companion object {
        /** Makers' packages, to recognise the kind of unit. Also listed in the manifest, or Android hides them. */
        val MAKERS = listOf("com.syu.ms", "com.syu.bt", "com.microntek.bootcontrol", "com.microntek.music", "com.microntek.bluetooth", "com.microntek.controlinfo", "com.nwd.can.sdk", "com.nwd.android.bt",
            "com.tw.bt", "com.tw.service", "com.ts.MainUI", "com.qf.bluetooth", "com.hcn.bluetoothservice", "com.chinatsp.ifly", "com.zjinnova.zlink")

        private val getter by lazy @SuppressLint("PrivateApi") { runCatching { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java) }.getOrNull() }
        fun property(name: String): String? = runCatching { getter?.invoke(null, name) as? String }.getOrNull()?.ifEmpty { null }
        fun properties(): Map<String, String> = runCatching {
            val p = ProcessBuilder("getprop").redirectErrorStream(true).start()
            p.inputStream.bufferedReader().useLines { l -> l.mapNotNull { LINE.matchEntire(it.trim())?.destructured?.let { (k, v) -> k to v } }.toMap() }
        }.getOrDefault(emptyMap())
        private val LINE = Regex("""\[(.+?)]: \[(.*)]""")
    }
}

/**
 * The service FYT/SYU head units use to share car state, spoken to directly because it has no public library.
 * This only registers for updates and never sends the unit a command. Numbers are from the open source
 * projects Dashwheel and FYTCanbusMonitor.
 */
class FytBus(private val context: Context) : ServiceConnection {
    /** Latest first number of each code in the "main" group. */
    val values = ConcurrentHashMap<Int, Int>()
    @Volatile private var module: IBinder? = null
    private var bound = false
    private val wanted = java.util.Collections.synchronizedSet(sortedSetOf(LIGHTS))

    private val callback = object : Binder() {
        init { attachInterface(null, "com.syu.ipc.IModuleCallback") }
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != 1) return super.onTransact(code, data, reply, flags)
            data.enforceInterface("com.syu.ipc.IModuleCallback")
            val key = data.readInt(); data.createIntArray()?.firstOrNull()?.let { values[key] = it }
            return true
        }
    }

    fun connect() {
        if (bound || !context.has(PACKAGE)) return
        bound = runCatching { context.bindService(Intent("com.syu.ms.toolkit").setClassName(PACKAGE, "app.ToolkitService"), this, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        Log.i("CTLauncher", "FYT service: $bound")
    }

    override fun onServiceConnected(n: ComponentName?, toolkit: IBinder?) {
        if (toolkit != null) thread { runCatching {
            val d = Parcel.obtain(); val r = Parcel.obtain()
            try {
                d.writeInterfaceToken("com.syu.ipc.IRemoteToolkit"); d.writeInt(0)
                toolkit.transact(1, d, r, 0); r.readException()
                module = r.readStrongBinder()?.takeIf { it.interfaceDescriptor == MODULE }
            } finally { d.recycle(); r.recycle() }
            wanted.toList().forEach { register(it) }
        }.onFailure { Log.w("CTLauncher", "FYT service", it) } }
    }

    override fun onServiceDisconnected(n: ComponentName?) { module = null; values.clear() } // Android reconnects by itself
    override fun onBindingDied(n: ComponentName?) { module = null; values.clear(); runCatching { context.unbindService(this) }; bound = false; connect() }

    /** Also follow these codes: all of them while learning, or the one that was learned. */
    fun follow(codes: Iterable<Int>) { val new = codes.filter { wanted.add(it) }; if (module != null && new.isNotEmpty()) thread { new.forEach { register(it) } } }

    private fun register(code: Int) {
        val d = Parcel.obtain()
        try { d.writeInterfaceToken(MODULE); d.writeStrongBinder(callback); d.writeInt(code); d.writeInt(1); module?.transact(3, d, null, IBinder.FLAG_ONEWAY) }
        catch (e: Exception) { Log.w("CTLauncher", "FYT code $code", e) } finally { d.recycle() }
    }

    companion object { const val LIGHTS = 4; val ALL = 0..255; private const val PACKAGE = "com.syu.ms"; private const val MODULE = "com.syu.ipc.IRemoteModule" }
}

/** Broadcasts that different makers send when the ignition goes on or off. */
object Ignition {
    val ON = setOf("com.fyt.boot.ACCON", "com.glsx.boot.ACCON", "com.cayboy.action.ACC_ON", "com.carboy.action.ACC_ON", "xy.android.acc.on", "com.unisound.intent.action.ACC_ON", "com.qf.action.ACC_ON",
        "com.zjinnova.zlink.action.POWER_ON", "com.microntek.startApp", "android.intent.action.ACTION_MT_COMMAND_SLEEP_OUT", "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON",
        "com.mediatek.intent.action.QUICKBOOT_POWERON", "com.mediatek.intent.action.BOOT_IPO", "autochips.intent.action.QB_POWERON")
    val OFF = setOf("com.fyt.boot.ACCOFF", "com.glsx.boot.ACCOFF", "com.cayboy.action.ACC_OFF", "com.carboy.action.ACC_OFF", "xy.android.acc.off", "com.unisound.intent.action.ACC_OFF", "com.qf.action.ACC_OFF",
        Intent.ACTION_SHUTDOWN)
}
