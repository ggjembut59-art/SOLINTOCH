package com.solin.touchmacro

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import rikka.shizuku.Shizuku

object Engine {
    @Volatile var svc: IInputService? = null
    private var args: Shizuku.UserServiceArgs? = null

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            svc = if (b != null && b.pingBinder()) IInputService.Stub.asInterface(b) else null
        }
        override fun onServiceDisconnected(n: ComponentName?) { svc = null }
    }

    fun bind(ctx: Context) {
        if (svc != null || args != null) return
        val a = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, InputService::class.java.name))
            .processNameSuffix("input").daemon(false).version(1)
        args = a
        try { Shizuku.bindUserService(a, conn) } catch (e: Exception) { args = null }
    }

    fun unbind() {
        call { it.stopAll() }
        args?.let { try { Shizuku.unbindUserService(it, conn, true) } catch (e: Exception) { } }
        args = null; svc = null
    }

    fun call(f: (IInputService) -> Unit) {
        svc?.let { try { f(it) } catch (e: Exception) { } }
    }
}
