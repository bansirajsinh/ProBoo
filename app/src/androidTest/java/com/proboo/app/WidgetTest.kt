package com.proboo.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.*
import com.proboo.app.focus.FocusSession
import com.proboo.app.tasks.*
import com.proboo.app.widgets.*
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.time.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WidgetTest {
    private val test=InstrumentationRegistry.getInstrumentation()
    private val c=test.targetContext
    private val day=LocalDate.of(2027,1,1)
    private val due=day.atTime(9,30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val snapshot=WidgetData(day, listOf(TaskStat(1,"Design review",due,null),
        TaskStat(2,"Read a chapter",due+3600000,null),TaskStat(3,"Journal",due+86400000,due)),
        Routine(listOf(Habit(1,"Walk","Morning"),Habit(2,"Read","Evening")),
            listOf(HabitAlert(1,480,true,false), HabitAlert(2,1200,false,false))),
        null, 7350000L, 14400000L, true, due,
        notes=listOf(NotePreview("a","Reading list","",day.toString(),true,false,1)),
        datedNotes=listOf(NotePreview("a","Reading list","",day.plusDays(5).toString(),true,false,1),
            NotePreview("b","Check design brief","",day.toString(),false,false,2)))

    @Test fun widgetRimCatchesLightButLeavesTheWallpaperTransparent() {
        val bitmap=Bitmap.createBitmap(600,420,Bitmap.Config.ARGB_8888)
        val rim=checkNotNull(c.getDrawable(R.drawable.widget_bg))
        rim.setBounds(0,0,600,420)
        rim.draw(Canvas(bitmap))
        for(y in 100..320 step 10) for(x in 100..500 step 10) {
            assertEquals(0,android.graphics.Color.alpha(bitmap.getPixel(x,y)))
        }
        assertTrue((0..85).any { y -> (0..135).any { x -> android.graphics.Color.alpha(bitmap.getPixel(x,y))>164 } })
        bitmap.recycle()
    }

    @Test fun launcherDeclaresNineResizableProviders() {
        val providers=AppWidgetManager.getInstance(c).installedProviders.associateBy { it.provider }
        for (kind in WidgetKind.entries) {
            val info=checkNotNull(providers[ComponentName(c,kind.provider)]) { kind.name }
            assertEquals(3,info.resizeMode and 3)
        }
    }

    @Test fun remoteViewsInflateAcrossFiveSizesWithRealControls() {
        val sizes=listOf(WidgetSize(134,110),WidgetSize(190,140),WidgetSize(210,280),WidgetSize(294,358),WidgetSize(364,442))
        for (kind in WidgetKind.entries.filterNot { it==WidgetKind.SHORTCUTS }) for (size in sizes) {
            val data=if(size.compact && size.width<150) WidgetData(day) else snapshot
            val views=WidgetViews(c,data).render(kind,size)
            val bitmap=test.run {
                var bitmap: Bitmap?=null
                runOnMainSync {
                    val frame=FrameLayout(c)
                    val v=views.apply(c,frame)
                    val density=c.resources.displayMetrics.density
                    val w=(size.width*density).toInt()
                    val h=(size.height*density).toInt()
                    v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
                    v.layout(0,0,w,h)
                    val label = v.findViewById<TextView>(R.id.widget_head).text.toString()
                    assertTrue(label.isNotEmpty())
                    if (kind == WidgetKind.NOTES) assertEquals("Notes", label)
                    assertTrue(v.findViewById<View>(R.id.widget_tool).isClickable)
                    if (kind==WidgetKind.FOCUS) {
                        val action = v.findViewById<TextView>(if(size.height < 132) R.id.widget_tool else R.id.metric_button)
                        assertEquals("Start focus", action.contentDescription.toString())
                        assertTrue(action.isClickable && action.text.isNotBlank() && action.visibility == View.VISIBLE)
                        val time = v.findViewById<TextView>(R.id.metric_value)
                        assertTrue(time.height >= time.lineHeight)
                    }
                    if (kind==WidgetKind.MONTH) {
                        val body=v.findViewById<android.widget.LinearLayout>(R.id.widget_body)
                        val previews=(0 until body.childCount).count { body.getChildAt(it).id==R.id.note_summary }
                        if (size.month) {
                            val cells=(1 until body.childCount-previews).flatMap { index ->
                                val week=body.getChildAt(index) as android.widget.LinearLayout
                                (0..6).map { week.getChildAt(it) as TextView }
                            }
                            assertEquals(3,cells.count { it.compoundDrawables[3]!=null })
                            assertNotNull(cells.first { it.contentDescription.toString().startsWith(day.toString()) }.compoundDrawables[3])
                        }
                        assertEquals(when(size.width) { 364 -> 2; 294 -> 1; else -> 0 },previews)
                        assertEquals(if (size.month) calendarGrid(YearMonth.from(day),java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek.value).size/7+1 else 2,body.childCount-previews)
                        assertTrue(body.getChildAt(1).findViewById<TextView>(R.id.week_1).isClickable)
                    }
                    if (size.width == 294 || size.width==134) {
                        bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
                    }
                }
                bitmap
            }
            bitmap?.let {
                File(c.getExternalFilesDir(null),"Widget${kind.name}${size.width}.png").outputStream().use { out ->
                    check(it.compress(Bitmap.CompressFormat.PNG,100,out))
                }
                it.recycle()
            }
        }
    }

    @Test fun countdownAndOrientationVariantsInflate() {
        val session=FocusSession(1,started=due,kind="Work",objective="Learn",target=1500000,
            boot=1,since=SystemClock.elapsedRealtime(),blockMinutes=25,awardMinutes=5)
        for(state in listOf("ACTIVE","PAUSED","REVIEW")) {
            val views=WidgetViews(c,snapshot.copy(focus=session.copy(status=state)))
            val rv=WidgetUpdates.responsive(Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,160)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,300)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,110)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,220)
            }) { views.render(WidgetKind.FOCUS,it) }
            test.runOnMainSync {
                val content=rv.apply(c,FrameLayout(c))
                val label=content.findViewById<TextView>(R.id.metric_button)
                assertEquals(when (state) {"ACTIVE" -> "Pause"; "PAUSED" -> "Resume"; else -> "Review"},label.text.toString())
            }
        }
    }

    @Test fun widgetCommandsPersistAndStaleTapsAreIgnored() = runBlocking {
        val app=EntryPointAccessors.fromApplication(c,WidgetEntry::class.java)
        val db=app.database()
        val date=LocalDate.now()
        val saved=app.tasks().save(Plan(TaskOccurrenceEntity(title="Widget test",start=due-3600000,due=due)))
        val habit=Habit(db.habits().insert(Habit(name="Widget example",period="Morning")),"Widget example","Morning")
        try {
            val id=saved.item.id
            WidgetUpdates.perform(c,listOf("task","$id","${due+1}"),date)
            assertNull(db.tasks().find(id)?.item?.completed)
            repeat(2) { WidgetUpdates.perform(c,listOf("task","$id","$due"),date) }
            assertNotNull(db.tasks().find(id)?.item?.completed)
            WidgetUpdates.perform(c,listOf("habit","${habit.id}",date.minusDays(1).toString()),date)
            assertFalse(db.tasks().habitComplete(habit.id,date.toString()))
            repeat(2) { WidgetUpdates.perform(c,listOf("habit","${habit.id}",date.toString()),date) }
            assertTrue(db.tasks().habitComplete(habit.id,date.toString()))
            assertEquals(1,db.habits().checkins().first().count { it.habit==habit.id })
        } finally {
            db.habits().remove(habit)
            db.tasks().find(saved.item.id)?.let { app.tasks().delete(it) }
        }
        Unit
    }
}
