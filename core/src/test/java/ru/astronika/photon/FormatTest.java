package ru.astronika.photon;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class FormatTest {
    @Test void localizedCatalogAndLayout()throws Exception{
        Workspace w=new Workspace(null);
        var all=Emoji.find(w,"Все","");
        assertEquals(3773,all.size());
        for(String key:all)assertTrue(Emoji.label(w,key).split(" · ").length>=3,key);
        assertTrue(Emoji.find(w,"Все","ракета").contains("🚀"));
        assertTrue(Emoji.find(w,"Все","hfrtnf").contains("🚀"));
        assertTrue(Emoji.find(w,"Все",":thumbs_up:").contains("👍"));
        assertEquals(6,Emoji.variants("👍").size());
        w.set("tone","4");assertEquals("👍🏾",Emoji.preferred(w,"👍"));
        assertEquals("👍🏻",Emoji.preferred(w,"👍🏻"));
        Emoji.used(w,"👍");Emoji.used(w,"🎉");Emoji.used(w,"🎉");Emoji.used(w,"😂");
        assertEquals("😂",Emoji.find(w,"Недавние","").get(0));assertEquals("🎉",Emoji.find(w,"Частые","").get(0));
    }
    @Test void formattingAndHiddenPreview()throws Exception{
        Workspace w=new Workspace(null);
        String id=w.customEmoji("Фотон"),code=Emoji.code(w,id);
        String value="**Отчёт** ||скрытый текст|| "+code;
        assertEquals("Отчёт •••• [Фотон]",Markup.preview(w,value));
        assertEquals(Markup.Style.EMOJI,Markup.parse(w,value).get(4).style);
        w.switchTo("m");assertTrue(Markup.preview(w,value).endsWith("[эмодзи недоступен]"));
    }
}
