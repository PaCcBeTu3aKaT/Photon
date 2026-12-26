package ru.astronika.photon;

import java.nio.file.*;
import java.util.*;
import java.time.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StudioTest {
    Workspace w;
    Editorial ed;
    String c;
    @BeforeEach void init()throws Exception{
        w=new Workspace(null);ed=new Editorial(w);c=w.chat("Блог","Канал");
    }
    @Test void proposalReviewSeriesAndCorrection(){
        String proposal=ed.suggest(c,"Выпуск 1"),id=ed.review(c,proposal,true);
        assertThrows(IllegalArgumentException.class,()->ed.review(c,proposal,true));
        w.set("noSuggestions."+c,"1");
        assertThrows(IllegalArgumentException.class,()->ed.suggest(c,"Текст"));
        w.set("series."+id,"Моя серия");
        ed.attach(id,"photo.png",UUID.randomUUID()+".bin","Фото");
        ed.attach(id,"image.pdf",UUID.randomUUID()+".bin","Файлы");
        ed.stage(id,"На согласовании");
        assertFalse(ed.canAttach(id,1));ed.stage(id,"Одобрено");
        String post=ed.publish(id);assertEquals(2,w.list("files."+post).size());
        assertEquals(List.of(post),ed.series(c).get("Моя серия"));
        assertEquals(List.of(post),new Search(w,"серия:\"моя серия\" тип:pdf",ZoneOffset.UTC).page(c,"",0,10));
        ed.correct(id,"Выпуск 1, редакция");assertEquals("Исправлено",w.get("stage."+id));
        assertEquals("Выпуск 1",w.title(w.list("versions."+post).get(0)));
        assertThrows(IllegalArgumentException.class,()->ed.stage(id,"Черновик"));
        ed.stage(id,"Снято");assertTrue(ed.series(c).isEmpty());assertFalse(w.d.accessible(post));
    }
    @Test void partialDateIsSafeDuringTyping(){
        assertDoesNotThrow(()->w.chats("",false,"с:2026-"));
        assertTrue(w.messages(c,"по:","").isEmpty());
    }
    @Test void keepMediaUntilLastReferenceAndSuccessfulWrite(@TempDir Path temp)throws Exception{
        var profiles=Map.of("g",new ProfileStoreTest.Memory(),"m",new ProfileStoreTest.Memory());
        var store=new ProfileStore(new ProfileStoreTest.Memory(),profiles::get).withMedia(temp.toFile());
        String draft=ed.draft(c,"Заголовок","Текст"),file=UUID.randomUUID()+".bin";
        Path folder=ProfileStore.directory(temp.toFile(),w.account()).toPath();
        Path attachment=Files.createFile(folder.resolve(file)),video=Files.createFile(folder.resolve("circle-1.mp4"));
        ed.attach(draft,"Фото",file,"Фото");
        String m=ed.publish(draft);w.set("video."+m,"circle-1.mp4");store.write(w.snapshot());
        String copy=w.d.copy(m);w.delete(m);store.write(w.snapshot());
        assertTrue(Files.exists(attachment));assertTrue(Files.exists(video));
        w.delete(copy);profiles.get("g").fail=true;
        assertThrows(java.io.IOException.class,()->store.write(w.snapshot()));
        assertTrue(Files.exists(attachment));assertTrue(Files.exists(video));
        profiles.get("g").fail=false;store.write(w.snapshot());
        assertFalse(Files.exists(attachment));assertFalse(Files.exists(video));
    }
}
