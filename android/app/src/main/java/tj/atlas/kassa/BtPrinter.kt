package tj.atlas.kassa

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Принтери чеки Bluetooth-и классикӣ (SPP): Xprinter, GOOJPRT, MTP-II, Sunmi ва ғ.
 * Пайваст 20 сония кушода мемонад, то чекҳои пай дар пай зуд чоп шаванд.
 */
class BtPrinter(private val a: MainActivity) {
    private val spp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var sock: BluetoothSocket? = null
    private var addr: String? = null
    private val closer = Runnable { exec.execute { closeSock() } }

    private fun adapter(): BluetoothAdapter? = (a.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private fun hasPerm(): Boolean = Build.VERSION.SDK_INT < 31 ||
        a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun devices(): String {
        val arr = JSONArray()
        if (!hasPerm()) return arr.toString()
        val ad = adapter() ?: return arr.toString()
        try {
            for (d in ad.bondedDevices ?: emptySet()) {
                arr.put(JSONObject().put("name", d.name ?: "").put("address", d.address).put("type", d.type))
            }
        } catch (e: SecurityException) { /* иҷозат нест */ }
        return arr.toString()
    }

    private fun result(id: String, ok: Boolean, error: String? = null) {
        val o = JSONObject().put("id", id).put("ok", ok)
        if (error != null) o.put("error", error)
        a.emit("bt", o)
    }

    @SuppressLint("MissingPermission")
    private fun connect(dev: BluetoothDevice): BluetoothSocket {
        val attempts = listOf<() -> BluetoothSocket>(
            { dev.createRfcommSocketToServiceRecord(spp) },
            { dev.createInsecureRfcommSocketToServiceRecord(spp) },
            { dev.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(dev, 1) as BluetoothSocket },
        )
        var last: Exception? = null
        for (mk in attempts) {
            var s: BluetoothSocket? = null
            try {
                s = mk()
                s.connect()
                return s
            } catch (e: Exception) {
                last = e
                try { s?.close() } catch (x: IOException) { /* */ }
            }
        }
        throw IOException(last?.message ?: "CONNECT_FAILED")
    }

    @SuppressLint("MissingPermission")
    fun print(id: String, address: String, data: ByteArray) {
        if (!hasPerm()) { result(id, false, "NO_PERMISSION"); return }
        exec.execute {
            try {
                main.removeCallbacks(closer)
                val ad = adapter() ?: throw IOException("NO_BLUETOOTH")
                if (!ad.isEnabled) throw IOException("BLUETOOTH_OFF")
                var s = sock
                if (s == null || !s.isConnected || addr != address) {
                    closeSock()
                    try { ad.cancelDiscovery() } catch (e: SecurityException) { /* */ }
                    s = connect(ad.getRemoteDevice(address))
                    sock = s
                    addr = address
                }
                val out = (s ?: throw IOException("NO_SOCKET")).outputStream
                var i = 0
                while (i < data.size) {
                    val n = minOf(1024, data.size - i)
                    out.write(data, i, n)
                    out.flush()
                    i += n
                    Thread.sleep(12)
                }
                result(id, true)
                main.postDelayed(closer, 20_000)
            } catch (e: Exception) {
                closeSock()
                result(id, false, e.message ?: "PRINT_FAILED")
            }
        }
    }

    private fun closeSock() {
        try { sock?.close() } catch (e: IOException) { /* */ }
        sock = null
        addr = null
    }

    fun close() { main.removeCallbacks(closer); exec.execute { closeSock() } }
}
