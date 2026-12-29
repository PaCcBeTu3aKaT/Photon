package ru.astronika.photon.ui.media

import ru.astronika.photon.Workspace
import ru.astronika.photon.ProfileStore

import android.app.Activity
import android.media.MediaRecorder
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.io.File

/** A short tap changes mode. A long press latches until explicit send or discard. */
class Recorder(private val owner:Activity,private val model:Workspace) {
    var active=false
        private set
    val video get()=model.flag("videoMode")
    private var device:MediaRecorder?=null
    private var file:File?=null
    private var start=0L
    private var pausedAt=0L
    val paused get()=pausedAt!=0L
    val seconds get()=((if(paused)pausedAt else SystemClock.elapsedRealtime())-start)/1000
    fun level():Int=runCatching{device?.maxAmplitude?:0}.getOrDefault(0)
    fun pause(){
        if(!active)return
        if(paused){
            device?.resume();start+=SystemClock.elapsedRealtime()-pausedAt;pausedAt=0L
        }else{device?.pause();pausedAt=SystemClock.elapsedRealtime()}
    }
    fun preview():String?{
        if(!active||file==null)return null
        if(device!=null){
            try{device!!.stop();device!!.release();device=null}
            catch(e:Exception){discard();return null}
            if(!paused)pausedAt=SystemClock.elapsedRealtime()
        }
        return file?.name
    }
    fun time()="%02d:%02d".format(seconds/60,seconds%60)
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun bind(button:View,begin:()->Unit){
        var held=false
        val fire=Runnable{if(button.isAttachedToWindow&&button.isEnabled){held=true;begin()}}
        button.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(v:View){}
            override fun onViewDetachedFromWindow(v:View){v.removeCallbacks(fire)}
        })
        button.setOnTouchListener{v,e->
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{held=false;v.postDelayed(fire,300)}
                MotionEvent.ACTION_CANCEL->v.removeCallbacks(fire)
                MotionEvent.ACTION_UP->{v.removeCallbacks(fire);if(!held)v.performClick()}
            }
            true
        }
    }
    @Suppress("DEPRECATION")
    fun begin():Boolean{
        if(active||video)return false
        if(!video){
            try{
                file=File.createTempFile("voice-",".m4a",ProfileStore.directory(owner.filesDir,model.account()))
                val rec=if(android.os.Build.VERSION.SDK_INT>=31)MediaRecorder(owner) else MediaRecorder()
                device=rec
                rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setOutputFile(file!!.absolutePath)
                rec.prepare();rec.start()
            }catch(e:Exception){discard();return false}
        }
        active=true;pausedAt=0L;start=SystemClock.elapsedRealtime()
        return true
    }
    fun discard(){
        runCatching { device?.release() };device=null
        file?.delete();file=null;active=false
    }
    fun send(chat:String):Boolean{
        val name=preview()?:return false
        val id=model.send(chat,"Я","Голосовое · "+time())
        model.set("audio.$id",name)
        active=false;file=null;return true
    }
}
