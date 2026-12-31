package ru.astronika.photon.ui;

import org.junit.jupiter.api.Test;
import ru.astronika.photon.Workspace;
import ru.astronika.photon.ui.conversation.MessagePresentation;
import ru.astronika.photon.ui.navigation.NavigationData;
import ru.astronika.photon.ui.theme.Palette;
import static org.junit.jupiter.api.Assertions.*;

final class PresentationTest {
    @Test void folderNavigationAndEmojiAppearance() throws Exception {
        Workspace w=new Workspace(null);String chat=w.get("current"),folder=w.create("folders","Отдельная");
        w.set("draft."+chat,"сохранить");
        assertTrue(NavigationData.moveToFolder(w,chat,folder));assertFalse(NavigationData.moveToFolder(w,chat,"absent"));
        var entry=new NavigationData.Entry(NavigationData.Kind.CHAT,chat);
        assertFalse(NavigationData.folderView(w,"",false,"","").contains(entry));
        assertTrue(NavigationData.folderView(w,"",false,"",folder).contains(entry));
        assertEquals("сохранить",w.get("draft."+chat));
        var pack=ru.astronika.photon.ui.media.EmojiAppearance.TWEMOJI;
        assertEquals(pack,ru.astronika.photon.ui.media.EmojiAppearance.selected(w));
        ru.astronika.photon.ui.media.EmojiAppearance.SYSTEM.select(w);
        assertEquals(ru.astronika.photon.ui.media.EmojiAppearance.SYSTEM,ru.astronika.photon.ui.media.EmojiAppearance.selected(w));
        ru.astronika.photon.ui.media.EmojiAppearance.NOTO.select(w);
        assertEquals(ru.astronika.photon.ui.media.EmojiAppearance.NOTO,ru.astronika.photon.ui.media.EmojiAppearance.selected(w));
        w.set("emojiAppearance","TWEMOJI");
        assertEquals(pack,ru.astronika.photon.ui.media.EmojiAppearance.selected(w));
        assertEquals(3,ru.astronika.photon.ui.media.EmojiAppearance.values().length);
        w.set("emojiAppearance","UNKNOWN");
        assertEquals(pack,ru.astronika.photon.ui.media.EmojiAppearance.selected(w));
        assertTrue(pack.twemoji(ru.astronika.photon.Emoji.index("😀")));
        assertFalse(pack.twemoji(-1));
        try(var stream=ru.astronika.photon.Emoji.class.getResourceAsStream("/emoji.tsv");
            var reader=new java.io.BufferedReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8))){
            int count=0;
            for(String line;(line=reader.readLine())!=null;){
                String key=line.split("\\t",2)[0];
                assertTrue(pack.twemoji(ru.astronika.photon.Emoji.index(key)),key);
                count++;
            }
            assertEquals(3773,count);
        }
        try(var stream=pack.getClass().getResourceAsStream("/emoji-twemoji.png")){
            assertNotNull(stream);
            var image=javax.imageio.ImageIO.read(stream);
            assertNotNull(image);
            assertEquals(2048,image.getWidth());
            assertEquals(1888,image.getHeight());
        }
        assertNotNull(pack.getClass().getResource("/TWEMOJI-GRAPHICS-LICENSE.txt"));
    }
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
    @Test void systemRowsAndIndependentGroups() throws Exception{
        Workspace w=new Workspace(null);
        var archive=new NavigationData.Entry(NavigationData.Kind.ARCHIVE,"archive");
        var saved=new NavigationData.Entry(NavigationData.Kind.SAVED,"saved");
        assertEquals(archive,NavigationData.chats(w,"",false,"").get(0));
        assertEquals(saved,NavigationData.chats(w,"",false,"").get(1));
        String c=w.chat("Example","Контакт"),folder=w.create("folders","Folder"),group=w.create("tabs","Group");
        w.set("folder."+c,folder);w.d.membership(group,c);
        var entry=new NavigationData.Entry(NavigationData.Kind.CHAT,c);
        var rows=NavigationData.chats(w,group,false,"");
        assertTrue(rows.contains(entry));assertFalse(rows.contains(archive));assertFalse(rows.contains(saved));
        w.set("arch."+c,"1");
        assertFalse(NavigationData.chats(w,group,false,"").contains(entry));
        assertTrue(NavigationData.chats(w,"",true,"").contains(entry));
        assertFalse(NavigationData.chats(w,"",true,"").contains(saved));
        w.set("archivePosition","Снизу");assertEquals(archive,NavigationData.chats(w,"",false,"").get(NavigationData.chats(w,"",false,"").size()-1));
    }
    @Test void batchForwardPreservesDraftAndValidatesAllRecipients() throws Exception{
        Workspace w=new Workspace(null);
        String c=w.chat("Source","Контакт"),d=w.chat("Target","Контакт");
        String a=w.send(c,"Александр","first"),b=w.send(c,"Я","second");
        w.set("time."+a,"1000");w.set("time."+b,"2000");
        w.set("draft."+d,"unsent");w.set("reply."+d,"previous");
        assertThrows(IllegalArgumentException.class,()->w.forwardMany(java.util.List.of(a,b),java.util.List.of(d,"missing"),"",false));
        assertTrue(w.list("history."+d).isEmpty());
        var result=w.forwardMany(java.util.List.of(b,a),java.util.List.of(d,"saved"),"note",false);
        assertEquals(6,result.size());assertEquals("first",w.title(result.get(0)));
        assertEquals("Александр",w.get("forwarded."+result.get(0)));
        assertEquals("note",w.title(result.get(2)));
        assertEquals("unsent",w.get("draft."+d));assertEquals("previous",w.get("reply."+d));
        assertTrue(w.list("saved").contains(result.get(3)));
        var hidden=w.forwardMany(java.util.List.of(a),java.util.List.of(d),"",true);
        assertEquals("",w.get("forwarded."+hidden.get(0)));
        assertThrows(IllegalArgumentException.class,()->w.deleteMessages(java.util.List.of(b,a),true));
        assertTrue(w.d.accessible(b));w.deleteMessages(java.util.List.of(b),true);assertFalse(w.d.accessible(b));
    }
    @Test void motionPreferences() throws Exception{
        Workspace w=new Workspace(null);
        assertEquals(200,ru.astronika.photon.ui.animation.Motion.millis(w,"title",200));
        w.set("animationSpeed","Быстрые");assertEquals(130,ru.astronika.photon.ui.animation.Motion.millis(w,"title",200));
        w.set("noAnimation.title","1");assertEquals(0,ru.astronika.photon.ui.animation.Motion.millis(w,"title",200));
        w.set("noAnimations","1");assertEquals(0,ru.astronika.photon.ui.animation.Motion.millis(w,"composer",200));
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
