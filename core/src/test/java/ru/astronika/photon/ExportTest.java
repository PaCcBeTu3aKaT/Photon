package ru.astronika.photon;

import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.file.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ExportTest {
    @TempDir Path temp;
    @Test void noHiddenMediaAndNoUserControlledPaths()throws Exception{
        Workspace w=new Workspace(null);
        String c=w.get("current"),other=w.chat("Сообщество","Канал");
        String a=w.send(c,"Я","Видно"),b=w.send(other,"Я","Скрыто");
        for(String id:List.of(a,b)){
            String f=w.create("files."+id,"../план.pdf");
            w.set("file."+f,id+".bin");Files.writeString(temp.resolve(id+".bin"),w.title(id));
            w.d.mark(id,true);
        }
        w.set("noCopy."+other,"1");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        new SavedExport(w).write(temp,bytes);
        try(var in=new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))){
            Set<String> seen=new TreeSet<>();
            for(ZipEntry e;(e=in.getNextEntry())!=null;){
                seen.add(e.getName());String text=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(text.contains("Скрыто"));
                if(e.getName().endsWith("pdf"))assertEquals("Видно",text);
            }
            assertEquals(Set.of("saved.json","saved.md","media.json","media/1.pdf"),seen);
        }
    }
    @Test void pollDoesNotConsumeDraftOrAllowVotingAfterClose()throws Exception{
        Workspace w=new Workspace(null);String c=w.get("current");w.set("draft."+c,"Пишу");
        assertThrows(IllegalArgumentException.class,()->Poll.create(w,c,"Куда?\nТуда\nТуда"));
        String m=Poll.create(w,c,"Когда?\nСегодня\nЗавтра");
        assertEquals("Пишу",w.get("draft."+c));String option=w.list("options."+m).get(0);
        Poll.vote(w,m,option);assertEquals(option,w.get("vote."+m));w.toggle("pollClosed."+m);
        assertThrows(IllegalArgumentException.class,()->Poll.vote(w,m,option));
    }
}
