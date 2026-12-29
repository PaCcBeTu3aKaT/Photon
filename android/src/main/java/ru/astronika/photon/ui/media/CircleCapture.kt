package ru.astronika.photon.ui.media

import ru.astronika.photon.Workspace
import ru.astronika.photon.ProfileStore

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Outline
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File

/** A pending camera request is not a recording. Only Finalize can enable sending. */
class CircleCapture(private val activity:ComponentActivity,private val model:Workspace) {
    private var provider:ProcessCameraProvider?=null
    private var recording:Recording?=null
    private var dialog:AlertDialog?=null
    private var file:File?=null
    private var player:VideoView?=null
    private var ticket=0
    private val executor=ContextCompat.getMainExecutor(activity)
    val active get()=dialog!=null

    fun discard(){
        ticket++
        recording?.close();recording=null
        provider?.unbindAll();provider=null
        player?.stopPlayback();player=null
        dialog?.dismiss();dialog=null
        file?.delete();file=null
    }
    private fun error(message:String){
        discard()
        Toast.makeText(activity,message,Toast.LENGTH_LONG).show()
    }
    private fun cancel(){
        AlertDialog.Builder(activity).setMessage("Удалить запись кружка?")
            .setNegativeButton("Продолжить",null).setPositiveButton("Удалить"){_,_->discard()}.show()
    }
    private fun round(v:View){
        v.outlineProvider=object:ViewOutlineProvider(){
            override fun getOutline(view:View,outline:Outline){outline.setOval(0,0,view.width,view.height)}
        }
        v.clipToOutline=true
    }
    fun begin(chat:String,sent:()->Unit){
        if(active)return
        val audio=!model.flag("silentVideo")
        val missing=listOfNotNull(Manifest.permission.CAMERA,if(audio)Manifest.permission.RECORD_AUDIO else null)
            .filter{ContextCompat.checkSelfPermission(activity,it)!=PackageManager.PERMISSION_GRANTED}
        if(missing.isNotEmpty()){
            activity.requestPermissions(missing.toTypedArray(),46);return
        }
        val rev=++ticket
        val content=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL}
        val status=TextView(activity).apply{setPadding(8,20,8,20);text="Подключение камеры…"}
        val frame=FrameLayout(activity)
        val metrics=activity.resources.displayMetrics
        val size=minOf(metrics.widthPixels*2/3,metrics.heightPixels/2)
        val camera=PreviewView(activity).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE}
        frame.addView(camera);round(frame)
        val controls=LinearLayout(activity).apply{gravity=Gravity.CENTER}
        val pause=Button(activity).apply{text="Пауза";isEnabled=false}
        val cancelButton=Button(activity).apply{text="Отмена";setOnClickListener{cancel()}}
        val stop=Button(activity).apply{text="Стоп";isEnabled=false}
        controls.addView(pause);controls.addView(cancelButton);controls.addView(stop)
        content.addView(status);content.addView(frame,size,size);content.addView(controls)
        dialog=AlertDialog.Builder(activity).setView(content).setCancelable(false).show()
        val future=ProcessCameraProvider.getInstance(activity)
        future.addListener({
            if(ticket!=rev)return@addListener
            try{
                val service=future.get();provider=service
                val lens=if(model.flag("rearCamera"))CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                if(!service.hasCamera(lens)){error("Выбранная камера недоступна. Смените её в настройках.");return@addListener}
                val preview=Preview.Builder().build().apply{setSurfaceProvider(camera.surfaceProvider)}
                val recorder=androidx.camera.video.Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.SD)).build()
                val capture=VideoCapture.withOutput(recorder)
                service.bindToLifecycle(activity,lens,preview,capture)
                val path=File.createTempFile("circle-",".mp4",ProfileStore.directory(activity.filesDir,model.account()));file=path
                var request=recorder.prepareRecording(activity,FileOutputOptions.Builder(path).build())
                if(audio)request=request.withAudioEnabled()
                var paused=false
                pause.setOnClickListener{
                    if(paused)recording?.resume() else recording?.pause()
                    paused=!paused;pause.text=if(paused)"Дальше" else "Пауза"
                }
                stop.setOnClickListener{
                    pause.isEnabled=false;stop.isEnabled=false;status.text="Сохранение…";recording?.stop()
                }
                recording=request.start(executor){event->
                    if(rev!=ticket){
                        if(event is VideoRecordEvent.Finalize)path.delete()
                    }else when(event){
                        is VideoRecordEvent.Start->{status.setTextColor(Color.rgb(226,80,74));status.text="●  00:00";pause.isEnabled=true;stop.isEnabled=true}
                        is VideoRecordEvent.Status->{
                            val seconds=event.recordingStats.recordedDurationNanos/1000000000
                            status.text="●  %02d:%02d".format(seconds/60,seconds%60)
                        }
                        is VideoRecordEvent.Finalize->{
                            recording=null;service.unbindAll()
                            if(event.hasError()||path.length()==0L)error("Не удалось записать видеосообщение")
                            else{
                                val seconds=event.recordingStats.recordedDurationNanos/1000000000
                                status.text="Предпросмотр  ·  %02d:%02d".format(seconds/60,seconds%60)
                                frame.removeAllViews()
                                val video=VideoView(activity).apply{setVideoPath(path.path)}
                                player=video;frame.addView(video,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
                                pause.isEnabled=true;pause.text="Пуск"
                                pause.setOnClickListener{if(video.isPlaying){video.pause();pause.text="Пуск"}else{video.start();pause.text="Пауза"}}
                                video.setOnCompletionListener{pause.text="Пуск"}
                                stop.isEnabled=true;stop.text="Отправить"
                                stop.setOnClickListener{
                                    if(rev==ticket&&model.d.writable(chat)){
                                        val id=model.send(chat,"Я","Кружок · %02d:%02d".format(seconds/60,seconds%60))
                                        model.set("video.$id",path.name);model.set("circle.$id","1")
                                        file=null;discard();sent()
                                    }
                                }
                            }
                        }
                        else->Unit
                    }
                }
            }catch(e:Exception){error("Проверьте доступ к камере и микрофону")}
        },executor)
    }
}
