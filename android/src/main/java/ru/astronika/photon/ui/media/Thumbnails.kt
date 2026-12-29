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
    fun display(file:File,max:Int,view:ImageView){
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
