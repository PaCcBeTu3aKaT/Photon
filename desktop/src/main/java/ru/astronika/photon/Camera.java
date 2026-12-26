package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javafx.scene.image.*;

/** Optional external encoder. No shell expansion, downloads or device probes at startup. */
final class Camera {
    static final int SIZE=144;
    final AtomicReference<byte[]> preview=new AtomicReference<>();
    final WritableImage image=new WritableImage(SIZE,SIZE);
    final Process process;
    final Path file;
    static List<String> options(){
        return List.of("-map","0:v:0","-map","0:a?","-map","1:a?","-vf",
            "crop=min(iw\\,ih):min(iw\\,ih),scale=480:480","-r","24","-pix_fmt","yuv420p",
            "-c:v","libx264","-preset","veryfast","-crf","25","-c:a","aac","-movflags","+faststart");
    }
    static List<String> command(String platform,String cam,String mic,boolean muted,Path file,boolean test){
        List<String> args=new ArrayList<>(List.of("ffmpeg","-hide_banner","-loglevel","error","-y"));
        if(test){
            args.addAll(List.of("-f","lavfi","-i","testsrc2=size=640x480:rate=24:duration=1"));
        }else if(platform.startsWith("Windows")){
            if(cam.isBlank()||!muted&&mic.isBlank())throw new IllegalArgumentException("Задайте имена устройств DirectShow в настройках");
            args.addAll(List.of("-f","dshow","-i","video="+cam+(muted?"":":audio="+mic)));
        }else if(platform.startsWith("Mac")){
            args.addAll(List.of("-f","avfoundation","-framerate","30","-i",(cam.isBlank()?"0":cam)+":"+(muted?"none":mic.isBlank()?"0":mic)));
        }else{
            if(!cam.isBlank()&&!cam.matches("/dev/video[0-9]+"))throw new IllegalArgumentException("Укажите устройство /dev/videoN");
            args.addAll(List.of("-f","v4l2","-i",cam.isBlank()?"/dev/video0":cam));
            if(!muted)args.addAll(List.of("-f","pulse","-i",mic.isBlank()?"default":mic));
        }
        args.addAll(options());
        if(test||muted||platform.startsWith("Windows")||platform.startsWith("Mac")){
            int index=args.indexOf("1:a?");args.remove(index);args.remove(index-1);
        }
        args.add(file.toAbsolutePath().toString());
        args.addAll(List.of("-map","0:v:0","-vf","fps=8,crop=min(iw\\,ih):min(iw\\,ih),scale=144:144","-pix_fmt","bgra","-f","rawvideo","pipe:1"));
        return args;
    }
    Camera(Workspace w,Path path)throws IOException{
        file=path;
        var args=command(System.getProperty("os.name"),w.get("cameraDevice"),w.get("movieMic"),w.flag("silentVideo"),path,false);
        process=new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Thread.ofPlatform().daemon().name("Photon camera").start(()->{
            try(InputStream in=process.getInputStream()){
                int size=SIZE*SIZE*4;
                for(byte[] b;(b=in.readNBytes(size)).length==size;)preview.set(b);
            }catch(IOException ignored){}
        });
    }
    boolean paint(){
        byte[] frame=preview.getAndSet(null);if(frame==null)return false;
        image.getPixelWriter().setPixels(0,0,SIZE,SIZE,PixelFormat.getByteBgraInstance(),frame,0,SIZE*4);return true;
    }
    void discard(){process.destroyForcibly();process.onExit().thenRun(()->{try{Files.deleteIfExists(file);}catch(IOException ignored){}});}
    boolean finish(){
        try{
            try(OutputStream out=process.getOutputStream()){out.write('q');out.flush();}
            if(process.waitFor(8,TimeUnit.SECONDS))return process.exitValue()==0&&Files.size(file)>0;
        }catch(IOException ignored){}catch(InterruptedException ex){Thread.currentThread().interrupt();}
        discard();return false;
    }
}
