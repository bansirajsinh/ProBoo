package com.proboo.app.data

import android.content.Context
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Small synchronous lookup for OS alarm callbacks that run without an activity. */
object ToneSettings {
    private fun prefs(context:Context)=context.getSharedPreferences("alarm_sound",Context.MODE_PRIVATE)
    fun uri(context:Context)=prefs(context).getString("ringtone","").orEmpty()
    fun title(context:Context)=prefs(context).getString("toneName","Device alarm sound").orEmpty()
    fun limitSound(context: Context) = prefs(context).getBoolean("limit_sound", true)
    fun limitSound(context: Context, enabled: Boolean) = prefs(context).edit().putBoolean("limit_sound", enabled).apply()
    fun use24(context:Context)=prefs(context).getBoolean("use24",false)
    fun use24(context:Context, value:Boolean)=prefs(context).edit().putBoolean("use24",value).apply()
    fun save(context:Context, sound:String, name:String)=prefs(context).edit()
        .putString("ringtone",sound).putString("toneName",name).apply()
    fun time(context:Context, minutes:Int):String = LocalTime.of(minutes/60,minutes%60)
        .format(DateTimeFormatter.ofPattern(if(use24(context))"HH:mm" else "h:mm a",Locale.US))
}
