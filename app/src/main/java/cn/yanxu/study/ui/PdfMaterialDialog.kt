package cn.yanxu.study.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private data class RenderedPage(val bitmap:Bitmap,val count:Int,val page:Int)
@Composable fun PdfMaterialDialog(file:File,initialPage:Int,close:()->Unit,onPageChanged:(Int)->Unit={}) {
    var page by rememberSaveable{ mutableIntStateOf(initialPage) }
    var jump by remember(page){mutableStateOf(page.toString())}
    var scale by rememberSaveable{ mutableFloatStateOf(1f) }
    var offsetX by rememberSaveable{ mutableFloatStateOf(0f) }
    var offsetY by rememberSaveable{ mutableFloatStateOf(0f) }
    val rendered by produceState<Result<RenderedPage>?>(null,file,page){
        value=withContext(Dispatchers.IO){runCatching{
            PdfRenderer(ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)).use{pdf->
                val index=(page-1).coerceIn(0,pdf.pageCount-1)
                pdf.openPage(index).use{source->
                    val width=1600
                    val height=(source.height.toLong()*width/source.width).coerceAtMost(3200).toInt()
                    val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    source.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    RenderedPage(bitmap,pdf.pageCount,index+1)
                }
            }
        }}
    }
    // C41：PDF 打开期间标记资料副本为活跃，存储清理不能删掉正在阅读的文件；Dispose 即释放。
    DisposableEffect(file) {
        val marker = File(file.parentFile, ".active").apply { parentFile?.mkdirs() }
        runCatching { marker.writeText(System.currentTimeMillis().toString()) }
        onDispose { runCatching { marker.delete() } }
    }
    LaunchedEffect(page){onPageChanged(page)}
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxSize()) {Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Text("计网原资料 · 离线PDF",style=MaterialTheme.typography.titleMedium)
                TextButton(close){Text("返回讲解")}
            }
            val image=rendered?.getOrNull()
            if(image!=null){
                // 翻页一行、缩放一行：竖屏与大字号下按钮不会被挤成竖排。
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){
                    TextButton({page=image.page-1},enabled=image.page>1,modifier=Modifier.widthIn(min=72.dp)){Text("上一页",maxLines=1,overflow=TextOverflow.Ellipsis)}
                    Text("${image.page} / ${image.count}",Modifier.padding(horizontal=4.dp),maxLines=1)
                    TextButton({page=image.page+1},enabled=image.page<image.count,modifier=Modifier.widthIn(min=72.dp)){Text("下一页",maxLines=1,overflow=TextOverflow.Ellipsis)}
                    OutlinedTextField(jump,{jump=it.filter{ch->ch.isDigit()}},Modifier.width(88.dp),label={Text("页码")},singleLine=true,keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Number))
                    TextButton({jump.toIntOrNull()?.takeIf{it in 1..image.count}?.let{page=it}},Modifier.widthIn(min=72.dp)){Text("跳转",maxLines=1,softWrap=false)}
                    TextButton({scale=(scale-0.25f).coerceAtLeast(1f);if(scale<=1f){offsetX=0f;offsetY=0f}},Modifier.widthIn(min=64.dp)){Text("缩小",maxLines=1)}
                    Text("${(scale*100).toInt()}%",maxLines=1,style=MaterialTheme.typography.labelMedium)
                    TextButton({scale=(scale+0.25f).coerceAtMost(4f)},Modifier.widthIn(min=64.dp)){Text("放大",maxLines=1)}
                    TextButton({scale=1f;offsetX=0f;offsetY=0f},Modifier.widthIn(min=64.dp)){Text("适宽",maxLines=1)}
                }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(image.page){
                    awaitEachGesture {
                        do {
                            val event=awaitPointerEvent()
                            val multi=event.changes.size>=2
                            if(multi || scale>1.01f){
                                val zoom=event.calculateZoom();val pan=event.calculatePan();val centroid=event.calculateCentroid()
                                if(zoom!=1f || pan!=Offset.Zero){
                                    val next=(scale*zoom).coerceIn(1f,4f)
                                    if(next<=1.01f){scale=1f;offsetX=0f;offsetY=0f}else{
                                        val ratio=next/scale
                                        offsetX=(offsetX-centroid.x)*ratio+centroid.x+pan.x
                                        offsetY=(offsetY-centroid.y)*ratio+centroid.y+pan.y
                                        scale=next
                                    }
                                    event.changes.forEach{it.consume()}
                                }
                            }
                        } while(event.changes.any{it.pressed})
                    }
                }){
                    if(scale<=1.01f){
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())){
                            Image(image.bitmap.asImageBitmap(),"原PDF第${image.page}页，可双指放大",Modifier.fillMaxWidth())
                        }
                    } else {
                        Image(image.bitmap.asImageBitmap(),"原PDF第${image.page}页，可双指缩放与拖动",
                            Modifier.fillMaxSize().graphicsLayer(scaleX=scale,scaleY=scale,translationX=offsetX,translationY=offsetY,transformOrigin=TransformOrigin(0f,0f)))
                    }
                }
                Text(if(scale>1.01f)"双指缩放，单指拖动；点“适宽”回到整页宽度" else "双指可直接放大；单指上下滚动",style=MaterialTheme.typography.labelSmall)
            } else if(rendered?.isFailure==true)Text("此页无法读取，请返回使用内置讲解与例题。")
            else CircularProgressIndicator()
        }}
    }
}
