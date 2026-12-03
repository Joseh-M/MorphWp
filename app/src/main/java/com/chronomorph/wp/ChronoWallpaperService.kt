package com.chronomorph.wp

import android.graphics.*
import android.net.Uri
import android.service.wallpaper.WallpaperService
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import org.json.JSONArray
import java.io.InputStream
import kotlin.math.max

/** Renders a persisted playlist directly to the system wallpaper surface. */
class ChronoWallpaperService : WallpaperService() {
    companion object { const val PREFS="chrono_morph_settings" }
    override fun onCreateEngine(): Engine = ChronoEngine()

    inner class ChronoEngine : Engine() {
        private val handler=Handler(Looper.getMainLooper())
        private var playlist=emptyList<String>()
        private var index=0
        private var visible=false
        private var movie:Movie?=null
        private var movieStream:InputStream?=null
        private var player:MediaPlayer?=null
        private var started=0L
        private val tick=object:Runnable { override fun run(){ if(!visible)return; advanceIfDue(); drawFrame(); handler.postDelayed(this,50) } }

        override fun onCreate(holder:SurfaceHolder){super.onCreate(holder); readPlaylist(); handler.post(tick)}
        override fun onVisibilityChanged(isVisible:Boolean){visible=isVisible;if(isVisible){readPlaylist();drawFrame();handler.removeCallbacks(tick);handler.post(tick)}else handler.removeCallbacks(tick)}
        override fun onSurfaceChanged(holder:SurfaceHolder,format:Int,width:Int,height:Int){super.onSurfaceChanged(holder,format,width,height);drawFrame()}
        override fun onDestroy(){handler.removeCallbacks(tick);stopPlayer();closeMovie();super.onDestroy()}
        private fun readPlaylist(){ val prefs=getSharedPreferences(PREFS,MODE_PRIVATE); val a=runCatching{JSONArray(prefs.getString("playlist","[]")?:"[]")}.getOrNull() ?: return; val fresh=(0 until a.length()).mapNotNull{a.optString(it).takeIf(String::isNotBlank)}; if(fresh!=playlist){playlist=fresh;index=0;started=System.currentTimeMillis();activateCurrent()} }
        private fun intervalMillis():Long { val p=getSharedPreferences(PREFS,MODE_PRIVATE); val n=p.getLong("interval",30).coerceAtLeast(1); val mult=when(p.getInt("unit",0)){1->3_600_000L;2->86_400_000L;3->604_800_000L;else->1_000L};return (n*mult).coerceAtMost(Long.MAX_VALUE/2) }
        private fun advanceIfDue(){if(playlist.size<2)return;if(System.currentTimeMillis()-started>=intervalMillis()){index=(index+1)%playlist.size;started=System.currentTimeMillis();activateCurrent()}}
        private fun activateCurrent(){if(playlist.isEmpty())return;closeMovie();stopPlayer();val uri=Uri.parse(playlist[index]);if(isVideo(uri)){runCatching{val mp=MediaPlayer();mp.setDataSource(this@ChronoWallpaperService,uri);mp.setSurface(surfaceHolder.surface);mp.isLooping=true;val sound=getSharedPreferences(PREFS,MODE_PRIVATE).getBoolean("audio",false);mp.setVolume(if(sound)1f else 0f,if(sound)1f else 0f);mp.setOnPreparedListener{if(visible)it.start()};mp.setOnErrorListener{m,_,_->m.release();if(player===m)player=null;true};player=mp;mp.prepareAsync()};}else{runCatching{val input=contentResolver.openInputStream(uri) ?: return; val bytes=input.readBytes();input.close();movie=Movie.decodeByteArray(bytes,0,bytes.size);if(movie!=null)movieStream=null}.onFailure{movie=null};drawFrame()} }
        private fun isVideo(uri:Uri):Boolean { val type=contentResolver.getType(uri)?.lowercase() ?: "";return type.startsWith("video/") }
        private fun stopPlayer(){runCatching{player?.setSurface(null);player?.release()};player=null}
        private fun closeMovie(){runCatching{movieStream?.close()};movieStream=null;movie=null}
        private fun drawFrame(){if(!visible||player?.isPlaying==true)return;val canvas=runCatching{surfaceHolder.lockCanvas()}.getOrNull()?:return;try{render(canvas)}finally{runCatching{surfaceHolder.unlockCanvasAndPost(canvas)}}}
        private fun render(canvas:Canvas){val w=canvas.width.toFloat();val h=canvas.height.toFloat();canvas.drawColor(Color.rgb(16,16,25));if(playlist.isEmpty())return
            val uri=Uri.parse(playlist[index]); val bitmap=if(movie==null)runCatching{contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it)}}.getOrNull() else null
            val save=canvas.save();if(bitmap!=null){val scale=max(w/bitmap.width,h/bitmap.height);val dw=bitmap.width*scale;val dh=bitmap.height*scale;val dst=RectF((w-dw)/2,(h-dh)/2,(w+dw)/2,(h+dh)/2);val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG);paint.colorFilter=filter();canvas.drawBitmap(bitmap,null,dst,paint);bitmap.recycle()}
            movie?.let{m->if(m.width()>0&&m.height()>0){val scale=max(w/m.width(),h/m.height());m.setTime((System.currentTimeMillis()%max(1,m.duration())).toInt());canvas.save();canvas.scale(scale,scale);m.draw(canvas,(w-m.width()*scale)/(2*scale),(h-m.height()*scale)/(2*scale),Paint(Paint.ANTI_ALIAS_FLAG));canvas.restore()}}
            canvas.restoreToCount(save)
            val alpha=getSharedPreferences(PREFS,MODE_PRIVATE).getInt("overlay",0)*95/100;if(alpha>0)canvas.drawColor(Color.argb(alpha,35,22,75))
            val caption=getSharedPreferences(PREFS,MODE_PRIVATE).getString("caption","").orEmpty();if(caption.isNotBlank()){val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.WHITE;textSize=w*.065f;textAlign=Paint.Align.CENTER;typeface=Typeface.create("sans-serif-medium",Typeface.BOLD);setShadowLayer(8f,0f,2f,Color.BLACK)};canvas.drawText(caption,w/2,h*.82f,p)}
        }
        private fun filter():ColorFilter {val p=getSharedPreferences(PREFS,MODE_PRIVATE);val saturation=p.getInt("saturation",100)/100f;val matrix=ColorMatrix().apply{setSaturation(saturation)};val hue=p.getInt("hue",0).toFloat();if(hue!=0f){val rotate=ColorMatrix();rotate.setRotate(0,hue);matrix.postConcat(rotate)};return ColorMatrixColorFilter(matrix)}
    }
}
