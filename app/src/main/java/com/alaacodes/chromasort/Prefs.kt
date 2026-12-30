package com.alaacodes.chromasort

import android.content.Context
import android.content.SharedPreferences
import com.alaacodes.chromasort.game.KeyValueStore
import com.alaacodes.chromasort.game.StatsRepository

class SharedPreferencesStore(private val p: SharedPreferences) : KeyValueStore {
    override fun getInt(key: String, def: Int) = try { p.getInt(key, def) } catch (t: Throwable) { def }
    override fun getString(key: String, def: String?) = try { p.getString(key, def) } catch (t: Throwable) { def }
    override fun getBoolean(key: String, def: Boolean) = try { p.getBoolean(key, def) } catch (t: Throwable) { def }
    override fun putInt(key: String, value: Int) { p.edit().putInt(key, value).apply() }
    override fun putString(key: String, value: String) { p.edit().putString(key, value).apply() }
    override fun putBoolean(key: String, value: Boolean) { p.edit().putBoolean(key, value).apply() }
    override fun remove(key: String) { p.edit().remove(key).apply() }
}

fun statsFor(context: Context) = StatsRepository(
    SharedPreferencesStore(context.getSharedPreferences(StatsRepository.PREFS_NAME, Context.MODE_PRIVATE)))
