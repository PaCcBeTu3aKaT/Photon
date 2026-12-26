package ru.astronika.photon;

import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class MediaShelfTest {
    @Test void packVisibilityAndOrdering()throws Exception{
        Workspace w=new Workspace(null);
        MediaShelf shelf=new MediaShelf(w,"Стикеры");
        String animals=shelf.create("Животные"),mine=shelf.create("Мои рисунки");
        String file=shelf.add("Рисунок.png",UUID.randomUUID()+".bin",animals);
        w.set("keywords."+file,"котёнок 🐈 🐱");w.add("favoriteFiles",file);
        for(String q:List.of("животные","КОТЕНОК","🐱"))assertEquals(List.of(file),shelf.find("Любимые",q));
        w.toggle("archived."+animals);
        assertTrue(shelf.find("Все","").isEmpty());
        w.add("pack."+mine,file);assertEquals(List.of(file),shelf.find("Все",""));
        assertTrue(shelf.find("Все","Животные").isEmpty());
        w.switchTo("m");assertTrue(shelf.find("Все","").isEmpty());
    }
    @Test void preserveDraftAndKeepFileUntilBothReferencesRemoved()throws Exception{
        Workspace w=new Workspace(null);MediaShelf shelf=new MediaShelf(w,"GIF");String c=w.get("current");
        String name=UUID.randomUUID()+".bin",f=shelf.add("Ракета.gif",name,"");
        w.set("draft."+c,"Пишу");String m=shelf.send(c,f);
        assertEquals("Пишу",w.get("draft."+c));assertEquals(List.of(f),shelf.find("Недавние",""));
        shelf.forget(f);assertEquals(name,w.get("file."+f));
        w.toggle("noCopy."+c);assertThrows(IllegalArgumentException.class,()->shelf.keep(m,f));
        w.toggle("noCopy."+c);shelf.keep(m,f);w.delete(m);
        assertEquals(name,w.get("file."+f));shelf.forget(f);assertEquals("",w.get("file."+f));
    }
    @Test void foldingRespectsAncestorsAndSiblingThreads()throws Exception{
        Workspace w=new Workspace(null);String t=w.d.thread(w.last(w.get("current")));
        String root=w.send(t,"Я","Вопрос");w.d.reply(t,root,"");
        String child=w.send(t,"Я","Ответ");w.d.reply(t,child,"");
        String deep=w.send(t,"Я","Подробности"),sibling=w.send(t,"Я","Второй вопрос");
        assertTrue(w.d.folded(deep,Set.of(root)));assertFalse(w.d.folded(sibling,Set.of(root)));
        assertFalse(w.d.folded(root,Set.of(root)));assertEquals(4,w.messages(t,"","").size());
    }
}
