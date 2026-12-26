package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Portable ZIP. Only assets belonging to accessible saved items enter the manifest. */
public final class SavedExport {
    private final String json,markdown;
    private final Map<String,String> media=new LinkedHashMap<>();
    private final List<String> names=new ArrayList<>();
    public SavedExport(Workspace w){
        List<String> ids=w.d.saved();
        ids.removeIf(m->w.flag("noCopy."+w.d.root(w.get("origin."+m))));
        Pages pages=new Pages(w,null);
        json=pages.json(ids);markdown=pages.markdown(ids);
        for(String m:ids){
            for(String file:w.list("files."+m))remember(m,w.get("file."+file),w.title(file));
            for(String k:new String[]{"audio.","video."})remember(m,w.get(k+m),w.get(k+m));
        }
    }
    void remember(String msg,String storage,String name){
        if(!storage.matches("[a-zA-Z0-9_-]+[.](bin|wav|m4a|mp4)"))return;
        String suffix=name.contains(".")?name.substring(name.lastIndexOf('.')):".bin";
        if(!suffix.matches("[.][a-zA-Z0-9]{1,10}"))suffix=".bin";
        String path="media/"+(media.size()+1)+suffix;
        media.put(path,storage);
        names.add("{\"message\":"+Pages.escape(msg)+",\"path\":"+Pages.escape(path)+",\"name\":"+Pages.escape(name)+"}");
    }
    static void entry(ZipOutputStream zip,String path,String body)throws IOException{
        zip.putNextEntry(new ZipEntry(path));zip.write(body.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
    public void write(Path directory,OutputStream dest)throws IOException{
        try(ZipOutputStream zip=new ZipOutputStream(dest)){
            entry(zip,"saved.json",json);entry(zip,"saved.md",markdown);
            entry(zip,"media.json","["+String.join(",",names)+"]");
            for(var e:media.entrySet()){
                Path path=directory.resolve(e.getValue());
                if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))throw new IOException("Недоступен файл "+e.getKey());
                zip.putNextEntry(new ZipEntry(e.getKey()));Files.copy(path,zip);zip.closeEntry();
            }
        }
    }
}
