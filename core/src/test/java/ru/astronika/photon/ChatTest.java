package ru.astronika.photon;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatTest {
    @Test void migrationAndReactions() throws Exception {
        Workspace w=new Workspace(null);
        String c=w.get("current"),m=w.send(c,"Я","Тест");
        w.toggle("heart."+m);
        assertTrue(w.actors(m,"❤️").contains("Я"));
        w.react(m,"❤️");assertTrue(w.reactions(m).isEmpty());
        String key=w.customEmoji("Фотон");
        w.favorite(key);w.react(m,key);
        for(String e:Emoji.find(w,"Смайлы и эмоции",""))w.react(m,e);
        assertTrue(w.reactions(m).size()>100);
        w=new Workspace(w.snapshot());
        assertEquals(key,w.quick().get(0));
        assertEquals(key,Emoji.find(w,"Мои","фот").get(0));
        assertTrue(w.actors(m,key).contains("Я"));
        w.switchTo("m");assertTrue(w.reactions(m).isEmpty());
        w.switchTo("g");w.pin(m);w.add("saved",m);w.set("reply."+c,m);
        w.delete(m);assertTrue(w.actors(m,key).isEmpty());assertEquals("",w.get("pinned."+c));
        assertEquals("",w.get("reply."+c));assertFalse(w.list("saved").contains(m));
    }
    @Test void countsAndAttachments() throws Exception {
        Workspace w=new Workspace(null);
        String c=w.get("current"),m=w.list("history."+c).get(2);
        w.react(m,"👍");assertEquals(2,w.actors(m,"👍").size());
        w.react(m,"👍");assertEquals(1,w.actors(m,"👍").size());
        w.set("audio."+m,"record.wav");
        String other=w.list("chats").get(1),copy=w.forward(m,other);
        w.removeChat(c);
        assertEquals("record.wav",w.get("audio."+copy));assertFalse(w.list("chats").contains(c));
        assertTrue(w.section(other,"Голосовые").contains(copy));
        assertTrue(Emoji.find(w,"Все","сердце").contains("❤️"));
    }
    @Test void removeAudioAfterLastReference() throws Exception {
        Workspace w=new Workspace(null);
        java.util.List<String> deleted=new java.util.ArrayList<>();
        w.onUnusedAudio(deleted::add);
        String msg=w.send(w.get("current"),"Я","Голосовое");
        w.set("audio."+msg,"voice-42.wav");
        String copy=w.forward(msg,w.list("chats").get(1));
        w.delete(msg);assertTrue(deleted.isEmpty());
        w.delete(copy);assertEquals(java.util.List.of("voice-42.wav"),deleted);
    }
    @Test void bothIconSetsHaveVisiblePixels() throws Exception {
        try(var stream=IconSheet.class.getResourceAsStream("/icons.png")){
            var image=javax.imageio.ImageIO.read(stream);
            int size=IconSheet.SIZE;
            assertEquals(size*2,image.getHeight());
            assertEquals(IconSheet.offset("circle_check")+size,image.getWidth());
            for(int y=0;y<image.getHeight();y+=size){
                for(int x=0;x<image.getWidth();x+=size){
                    int[] pixels=image.getRGB(x,y,size,size,null,0,size);
                    assertTrue(java.util.Arrays.stream(pixels).anyMatch(p->(p>>>24)>128),
                        "Empty icon at "+x+", "+y);
                }
            }
        }
    }
}
