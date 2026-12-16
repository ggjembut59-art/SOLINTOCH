package com.solin.touchmacro

import android.os.IBinder
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.LockSupport
import kotlin.system.exitProcess

// Berjalan di proses shell lewat Shizuku
class InputService : IInputService.Stub() {
    private val iface = Class.forName("android.hardware.input.IInputManager")
    private val im: Any = run {
        val b = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java).invoke(null, "input") as IBinder
        Class.forName("android.hardware.input.IInputManager\$Stub")
            .getMethod("asInterface", IBinder::class.java).invoke(null, b)!!
    }
    private val inject = iface.getMethod("injectInputEvent", InputEvent::class.java, Integer.TYPE)

    private val on = BooleanArray(32)
    private val px = FloatArray(32)
    private val py = FloatArray(32)
    private var downTime = 0L
    private val tokens = ConcurrentHashMap<Int, Any>()
    private val rnd = Random()

    // kind: 0 = down, 1 = move, 2 = up
    @Synchronized
    private fun send(kind: Int, id: Int, x: Float, y: Float) {
        when (kind) {
            0 -> { if (on[id]) return; on[id] = true; px[id] = x; py[id] = y }
            1 -> { if (!on[id]) return; px[id] = x; py[id] = y }
            else -> if (!on[id]) return
        }
        val ids = (0 until 32).filter { on[it] }
        val n = ids.size
        val idx = ids.indexOf(id)
        val props = Array(n) { i ->
            PointerProperties().also { it.id = ids[i]; it.toolType = MotionEvent.TOOL_TYPE_FINGER }
        }
        val coords = Array(n) { i ->
            PointerCoords().also { it.x = px[ids[i]]; it.y = py[ids[i]]; it.pressure = 1f; it.size = 1f }
        }
        val shift = idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        val action = when (kind) {
            0 -> if (n == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN or shift
            1 -> MotionEvent.ACTION_MOVE
            else -> if (n == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP or shift
        }
        val t = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = t
        val ev = MotionEvent.obtain(
            downTime, t, action, n, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
        )
        try { inject.invoke(im, ev, 0) } catch (e: Exception) { }
        ev.recycle()
        if (kind == 2) on[id] = false
    }

    private fun waitMs(ms: Float) {
        if (ms > 0f) LockSupport.parkNanos((ms * 1_000_000f).toLong())
    }

    private fun j(n: Int) = if (n > 0) (rnd.nextInt(n * 2 + 1) - n).toFloat() else 0f

    override fun destroy() { exitProcess(0) }

    override fun down(id: Int, x: Float, y: Float) = send(0, id, x, y)
    override fun up(id: Int) = send(2, id, 0f, 0f)

    override fun startTurbo(id: Int, x: Float, y: Float, intervalMs: Float, holdMs: Float, jitter: Int) {
        val tk = Any(); tokens[id] = tk
        Thread {
            while (tokens[id] === tk) {
                send(0, id, x + j(jitter), y + j(jitter))
                waitMs(holdMs)
                send(2, id, 0f, 0f)
                waitMs(intervalMs)
            }
            send(2, id, 0f, 0f)
        }.start()
    }

    // data: per langkah 6 angka = x1, y1, x2, y2, tahan/durasi(ms), jeda(ms)
    // x2 < 0 = ketuk, x2 >= 0 = geser, x1 < 0 = hanya menunggu
    override fun runSteps(id: Int, data: FloatArray, loop: Int, jitter: Int) {
        val tk = Any(); tokens[id] = tk
        Thread {
            var round = 0
            while (tokens[id] === tk && (loop == 0 || round < loop)) {
                var i = 0
                while (i + 5 < data.size && tokens[id] === tk) {
                    val x1 = data[i]; val y1 = data[i + 1]
                    val x2 = data[i + 2]; val y2 = data[i + 3]
                    val hold = data[i + 4]; val delay = data[i + 5]
                    if (x1 >= 0f) {
                        if (x2 < 0f) {
                            send(0, id, x1 + j(jitter), y1 + j(jitter))
                            waitMs(hold)
                            send(2, id, 0f, 0f)
                        } else {
                            val n = maxOf(1, (hold / 4f).toInt())
                            send(0, id, x1, y1)
                            for (k in 1..n) {
                                val f = k / n.toFloat()
                                send(1, id, x1 + (x2 - x1) * f, y1 + (y2 - y1) * f)
                                waitMs(hold / n)
                            }
                            send(2, id, 0f, 0f)
                        }
                    }
                    waitMs(delay)
                    i += 6
                }
                round++
            }
            send(2, id, 0f, 0f)
            tokens.remove(id, tk)
        }.start()
    }

    override fun stop(id: Int) { tokens.remove(id) }
    override fun stopAll() { tokens.clear() }
}
