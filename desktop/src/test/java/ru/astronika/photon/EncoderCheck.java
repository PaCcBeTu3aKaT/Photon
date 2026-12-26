package ru.astronika.photon;

import java.nio.file.*;
import java.util.concurrent.TimeUnit;

/** Hardware-independent test, invoked explicitly on hosts with FFmpeg. */
public final class EncoderCheck {
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("photon-check",".mp4");
        try{
            Process p=new ProcessBuilder(Camera.command("Linux","","",true,file,true))
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            long bytes=p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            if(!p.waitFor(5,TimeUnit.SECONDS)||p.exitValue()!=0||bytes!=8*144*144*4||Files.size(file)==0)
                throw new AssertionError("Invalid preview or movie: "+bytes);
            Process probe=new ProcessBuilder("ffprobe","-v","error","-select_streams","v:0","-show_entries",
                "stream=codec_name,width,height,nb_frames","-of","csv=p=0",file.toString()).start();
            String stream=new String(probe.getInputStream().readAllBytes()).trim();
            if(probe.waitFor()!=0||!stream.equals("h264,480,480,24"))throw new AssertionError(stream);
            System.out.println("PHOTON_VIDEO_OK "+stream+" preview frames = 8");
        }finally{Files.deleteIfExists(file);}
    }
}
