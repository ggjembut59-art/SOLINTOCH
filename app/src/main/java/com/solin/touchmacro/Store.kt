package com.solin.touchmacro

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

// type: 0 Key, 1 Multiply, 2 Swipe, 3 Order, 4 Macro
class Btn(var type: Int, var tx: Int, var ty: Int) {
    var pts = mutableListOf<IntArray>()
    var hold = true
    var toggle = false
    var interval = 20f
    var dur = 20f
    var jitter = 0
    var script = ""
}

object Store {
    private fun p(c: Context) = c.getSharedPreferences("solin", Context.MODE_PRIVATE)
    private fun key(pkg: String, land: Boolean) = "k2_${pkg}_${if (land) "l" else "p"}"

    fun games(c: Context): MutableList<String> {
        val a = JSONArray(p(c).getString("games", "[]"))
        return MutableList(a.length()) { a.getString(it) }
    }

    fun saveGames(c: Context, l: List<String>) {
        p(c).edit().putString("games", JSONArray(l).toString()).apply()
    }

    fun load(c: Context, pkg: String, land: Boolean): MutableList<Btn> {
        val out = mutableListOf<Btn>()
        try {
            val a = JSONArray(p(c).getString(key(pkg, land), "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val b = Btn(o.getInt("type"), o.getInt("tx"), o.getInt("ty"))
                val ps = o.getJSONArray("pts")
                for (j in 0 until ps.length()) {
                    val q = ps.getJSONArray(j)
                    b.pts.add(intArrayOf(q.getInt(0), q.getInt(1)))
                }
                b.hold = o.getBoolean("hold")
                b.toggle = o.getBoolean("toggle")
                b.interval = o.getDouble("interval").toFloat()
                b.dur = o.getDouble("dur").toFloat()
                b.jitter = o.getInt("jitter")
                b.script = o.getString("script")
                out.add(b)
            }
        } catch (e: Exception) { }
        return out
    }

    fun save(c: Context, pkg: String, land: Boolean, list: List<Btn>) {
        val a = JSONArray()
        list.forEach { b ->
            val ps = JSONArray()
            b.pts.forEach { ps.put(JSONArray().put(it[0]).put(it[1])) }
            a.put(
                JSONObject().put("type", b.type).put("tx", b.tx).put("ty", b.ty)
                    .put("pts", ps).put("hold", b.hold).put("toggle", b.toggle)
                    .put("interval", b.interval.toDouble()).put("dur", b.dur.toDouble())
                    .put("jitter", b.jitter).put("script", b.script)
            )
        }
        p(c).edit().putString(key(pkg, land), a.toString()).apply()
    }
}
