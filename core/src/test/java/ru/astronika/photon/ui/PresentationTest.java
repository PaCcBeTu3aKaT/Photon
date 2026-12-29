package ru.astronika.photon.ui;

import org.junit.jupiter.api.Test;
import ru.astronika.photon.Workspace;
import ru.astronika.photon.ui.conversation.MessagePresentation;
import ru.astronika.photon.ui.navigation.NavigationData;
import ru.astronika.photon.ui.theme.Palette;
import static org.junit.jupiter.api.Assertions.*;

final class PresentationTest {
    @Test void foldersPinSearchAndDraft() throws Exception {
        Workspace w=new Workspace(null);
        String chat=w.get("current"), folder=w.create("folders","Тестовая папка");
        w.set("folder."+chat,folder);
        w.set("draft."+chat,"Тестовый черновик");
        w.set("closed."+folder,"1");
        var entry=new NavigationData.Entry(NavigationData.Kind.CHAT,chat);
        assertFalse(NavigationData.chats(w,"",false,"").contains(entry));
        w.add("top.",chat);
        assertEquals(1,NavigationData.chats(w,"",false,"").stream().filter(entry::equals).count());
        var row=NavigationData.row(w,chat,"");
        assertTrue(row.pinned());
        assertTrue(row.draft());
        assertEquals("Черновик: Тестовый черновик",row.preview());
    }
    @Test void dayAndAuthorGrouping() throws Exception {
        Workspace w=new Workspace(null);String chat=w.get("current");
        String a=w.send(chat,"Я","a"), b=w.send(chat,"Я","b"), c=w.send(chat,"Друг","c");
        long start=System.currentTimeMillis();
        w.set("time."+a,Long.toString(start));
        w.set("time."+b,Long.toString(start));
        w.set("time."+c,Long.toString(start));
        assertTrue(MessagePresentation.row(w,chat,a,"").newDay());
        assertFalse(MessagePresentation.row(w,chat,b,a).groupStart());
        assertTrue(MessagePresentation.row(w,chat,c,b).groupStart());
        w.set("layout."+chat,"Лента");assertTrue(MessagePresentation.flat(w,chat));
        w.set("layout."+chat,"Пузыри");assertFalse(MessagePresentation.flat(w,chat));
        assertNotEquals(Palette.of(true).base(),Palette.of(false).base());
    }
}
