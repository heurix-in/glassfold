package com.heurix.glassfold.data

import android.content.Context

enum class SortBy(val label: String) {
    Default("Camera first, then newest"),
    Name("Name, A to Z"),
    Date("Newest first"),
    Size("Largest first"),
}

/** Small on-phone settings: favourites, hidden and pinned albums, and how albums are sorted. */
class Library(ctx: Context) {
    private val sp = ctx.getSharedPreferences("library", Context.MODE_PRIVATE)

    private fun ids(key: String): Set<Long> =
        sp.getStringSet(key, emptySet())!!.mapNotNull { it.toLongOrNull() }.toSet()

    private fun put(key: String, v: Set<Long>) {
        sp.edit().putStringSet(key, v.map { it.toString() }.toSet()).apply()
    }

    val favourites: Set<Long> get() = ids("fav")
    val hidden: Set<Long> get() = ids("hidden")
    val pinned: Set<Long> get() = ids("pinned")

    fun setFavourite(ids: Collection<Long>, on: Boolean) =
        put("fav", favourites.toMutableSet().apply { if (on) addAll(ids) else removeAll(ids.toSet()) })

    fun setHidden(id: Long, on: Boolean) = put("hidden", hidden.toMutableSet().apply { if (on) add(id) else remove(id) })
    fun setPinned(id: Long, on: Boolean) = put("pinned", pinned.toMutableSet().apply { if (on) add(id) else remove(id) })

    /** Smooth mode: folders drawn once into their own layer and moved while scrolling, without drop shadows. On by default. */
    var smooth: Boolean
        get() = sp.getBoolean("smooth", true)
        set(v) { sp.edit().putBoolean("smooth", v).apply() }

    var sort: SortBy
        get() = runCatching { SortBy.valueOf(sp.getString("sort", null) ?: "") }.getOrDefault(SortBy.Default)
        set(v) { sp.edit().putString("sort", v.name).apply() }
}
