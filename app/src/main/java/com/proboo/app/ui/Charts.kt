package com.proboo.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable
fun Chart(labels:List<String>, values:List<Long?>, format:(Long)->String,line:Boolean=false,heat:Boolean=false) {
    if(labels.isEmpty()) return
    var selected by remember(labels,values) { mutableIntStateOf(values.indexOfLast {it!=null}.coerceAtLeast(0)) }
    val peak=maxOf(1L,values.maxOfOrNull {it ?: 0L} ?: 0L)
    val tint=colors.primary
    val grid=colors.outlineVariant
    val track=colors.surfaceVariant
    val progress=remember { Animatable(0f) }
    LaunchedEffect(values) { progress.snapTo(0f); progress.animateTo(1f,tween(260)) }
    val detail="${labels[selected]}  ·  ${values[selected]?.let(format) ?: "No records"}"
    Text(detail,style=fonts.labelLarge,color=tint)
    Canvas(Modifier.fillMaxWidth().height(if(heat) 82.dp else 120.dp)
        .semantics { contentDescription=detail
            customActions=listOf(CustomAccessibilityAction("Next value") { selected=(selected+1)%labels.size;true },
                CustomAccessibilityAction("Previous value") { selected=(selected+labels.size-1)%labels.size;true }) }
        .pointerInput(labels) { detectTapGestures { p->
            val columns=if(heat)12 else labels.size
            selected=((p.x/size.width*columns).toInt().coerceIn(0,columns-1)+
                if(heat && p.y>=size.height/2)12 else 0).coerceAtMost(labels.lastIndex)
        } }) {
        val count=if(heat)12 else labels.size
        val step=size.width/count
        val gap=min(step*.25f,12.dp.toPx())
        val h=size.height-12.dp.toPx()
        if(!heat) repeat(3) {
            val y=6.dp.toPx()+it*h/2
            drawLine(grid,Offset(0f,y),Offset(size.width,y),1.dp.toPx())
        }
        var prev:Offset?=null
        for(i in values.indices) {
            val raw=values[i]
            val amount=((raw ?: 0L).toFloat()/peak)*progress.value
            val center=step*(i%count+.5f)
            val y=h*(1-amount)+6.dp.toPx()
            val color=if(selected==i)tint else tint.copy(alpha=.52f)
            if(heat) {
                val rect=Size(step-6.dp.toPx(),size.height/2-6.dp.toPx())
                val start=Offset(center-rect.width/2,i/12*size.height/2+3.dp.toPx())
                drawRoundRect(tint.copy(alpha=.09f+.91f*amount),start,rect,CornerRadius(5.dp.toPx()))
                if(selected==i) drawRoundRect(tint,start,rect,CornerRadius(5.dp.toPx()),style=Stroke(2.dp.toPx()))
            } else if(line) {
                val p=Offset(center,y)
                if(raw!=null) {
                    prev?.let {drawLine(tint,it,p,2.dp.toPx(),StrokeCap.Round)}
                    drawCircle(tint,if(i==selected)5.dp.toPx() else 2.dp.toPx(),p)
                    prev=p
                } else prev=null
            } else {
                val bar=min(step-gap,30.dp.toPx())
                val top=min(y,h+3.dp.toPx())
                drawRoundRect(if(raw==null)track else color,Offset(center-bar/2,top),
                    Size(bar,h+6.dp.toPx()-top),CornerRadius(min(bar/2,6.dp.toPx())))
            }
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        val ticks=if(labels.size<=7)labels else listOf(labels.first(),labels[labels.size/2],labels.last())
        ticks.forEach { Text(if(labels.size==7) it.take(2) else it,style=fonts.labelSmall,color=colors.onSurfaceVariant) }
    }
}

@Composable fun Categories(rows:Map<String,Long>) {
    val total=rows.values.sum()
    if(total==0L) { Hint("No recorded usage in this range."); return }
    val palette=listOf(colors.primary,colors.secondary,colors.tertiary,colors.onSurfaceVariant,colors.error)
    val groups=rows.entries.sortedByDescending {it.value}
    var selected by remember(rows) { mutableIntStateOf(-1) }
    val values=groups.mapIndexed { i,g-> g.value.toFloat()/total to palette[i%palette.size] }
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        Dial(values,Modifier.widthIn(max=196.dp).fillMaxWidth().pointerInput(rows) {
            detectTapGestures { point->
                val a=(atan2((point.y-size.height/2).toDouble(),(point.x-size.width/2).toDouble())/(2*PI)+1.25)%1
                var edge=0f
                selected=values.indexOfFirst {edge+=it.first;edge>a}
            }
        }) {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Text(duration(groups.getOrNull(selected)?.value ?: total),style=fonts.titleLarge)
                Text(if(selected<0)"Screen time" else "Selected",style=fonts.bodySmall)
            }
        }
        groups.forEachIndexed { i,g->
            Row(Modifier.fillMaxWidth().clickable {selected=if(selected==i)-1 else i}.heightIn(min=48.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).background(values[i].second,CircleShape))
                Text(g.key,Modifier.weight(1f),style=if(selected==i)fonts.titleSmall else fonts.bodyMedium)
                Text(duration(g.value),style=fonts.labelLarge)
            }
        }
    }
}
