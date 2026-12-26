package ru.astronika.photon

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
    val seconds get()=(SystemClock.elapsedRealtime()-start)/1000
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
        if(active)return false
        if(!video){
            try{
                file=File.createTempFile("voice-",".m4a",owner.filesDir)
                val rec=if(android.os.Build.VERSION.SDK_INT>=31)MediaRecorder(owner) else MediaRecorder()
                device=rec
                rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setOutputFile(file!!.absolutePath)
                rec.prepare();rec.start()
            }catch(e:Exception){discard();return false}
        }
        active=true;start=SystemClock.elapsedRealtime()
        return true
    }
    fun discard(){
        runCatching { device?.release() };device=null
        file?.delete();file=null;active=false
    }
    fun send(chat:String):Boolean{
        if(!active)return false
        if(!video){
            try{device!!.stop();device!!.release();device=null}
            catch(e:Exception){discard();return false}
        }
        val id=model.send(chat,"Я",(if(video)"Кружок · макет · " else "Голосовое · ")+time())
        if(video)model.toggle("circle.$id") else model.set("audio.$id",file!!.name)
        if(chat=="saved")model.add("saved",id)
        active=false;file=null;return true
    }
}
