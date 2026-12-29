package ru.astronika.photon.ui.media

import ru.astronika.photon.Workspace

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors

/** Decode bounded previews off the UI thread, never sharing an account's cache. */
class Thumbnails(private val owner:Activity){
    private val worker=Executors.newFixedThreadPool(2)
    private var generation=0
    private val cache=object:LruCache<String,Bitmap>(12*1024*1024){
        override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount
    }
    fun clear(){generation++;cache.evictAll()}
    fun close(){clear();worker.shutdownNow()}
    fun display(file:File,max:Int,view:ImageView,animated:Boolean=false){
        (view.drawable as? android.graphics.drawable.Animatable)?.stop()
        if(animated&&android.os.Build.VERSION.SDK_INT>=28){
            val current=generation;val key=file.path+"@animated"+max
            view.tag=key;view.setImageDrawable(null)
            worker.execute{
                val drawable=runCatching{
                    android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(file)){decoder,info,_->
                        val longest=maxOf(info.size.width,info.size.height)
                        if(longest>max)decoder.setTargetSize((info.size.width.toLong()*max/longest).toInt().coerceAtLeast(1),(info.size.height.toLong()*max/longest).toInt().coerceAtLeast(1))
                    }
                }.getOrNull()
                owner.runOnUiThread{
                    if(!owner.isDestroyed&&generation==current&&view.tag==key&&view.isAttachedToWindow&&drawable!=null){
                        view.setImageDrawable(drawable)
                        if(drawable is android.graphics.drawable.AnimatedImageDrawable){
                            drawable.repeatCount=android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
                            drawable.start()
                            view.addOnAttachStateChangeListener(object:android.view.View.OnAttachStateChangeListener{
                                override fun onViewAttachedToWindow(v:android.view.View){if(view.drawable===drawable)drawable.start()}
                                override fun onViewDetachedFromWindow(v:android.view.View){drawable.stop();view.removeOnAttachStateChangeListener(this)}
                            })
                        }
                    }
                }
            }
            return
        }
        val id=file.path+"@"+max
        val current=generation
        view.tag=id
        val hit=cache.get(id)
        if(hit!=null){view.setImageBitmap(hit);return}
        view.setImageDrawable(null)
        worker.execute{
            val bitmap=decode(file,max)?:return@execute
            owner.runOnUiThread{
                if(!owner.isDestroyed&&generation==current&&view.tag==id){
                    cache.put(id,bitmap)
                    view.setImageBitmap(bitmap)
                }
            }
        }
    }
    companion object {
        fun decode(file:File,max:Int):Bitmap?{
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(file.path,opts)
            val extent=maxOf(opts.outWidth,opts.outHeight)
            if(extent !in 1..32768)return null
            var factor=1
            while(extent/factor>max)factor*=2
            opts.inJustDecodeBounds=false;opts.inSampleSize=factor
            return BitmapFactory.decodeFile(file.path,opts)
        }
    }
}
