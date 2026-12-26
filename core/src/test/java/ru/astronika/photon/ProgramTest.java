package ru.astronika.photon;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class ProgramTest {
    Workspace w;
    String c,m;
    @BeforeEach void setup()throws Exception{
        w=new Workspace(null);c=w.get("current");m=w.last(c);
    }
    @Test void migrateSinglePinAndKeepIndependentCopies()throws Exception{
        w.set("pinned."+c,m);
        String copy=w.d.copy(m),second=w.send(c,"Я","Второе");
        w.pin(second);
        w=new Workspace(w.snapshot());
        assertEquals(List.of(second,m),w.pins(c));w.delete(second);
        assertEquals(m,w.get("pinned."+c));
        w.delete(m);assertFalse(w.d.saved().contains(m));assertTrue(w.d.saved().contains(copy));
        assertFalse(w.title(copy).isEmpty());assertTrue(w.pins(c).isEmpty());
    }
    @Test void explicitReactionIntentAndPolicy(){
        w.reaction(m,"🔥",true);w.reaction(m,"🔥",true);
        assertEquals(List.of("Я"),w.actors(m,"🔥"));
        w.set("reactionPolicy."+c,"Отключены");
        assertThrows(IllegalArgumentException.class,()->w.reaction(m,"👍",true));
        w.reaction(m,"🔥",false);w.reaction(m,"🔥",false);assertTrue(w.actors(m,"🔥").isEmpty());
    }
    @Test void archiveAndUserOverrides(){
        String tab=w.create("tabs","Личные");w.set("rule."+tab,"Контакт");
        assertTrue(w.d.matches(tab,c));w.d.membership(tab,c);assertFalse(w.d.matches(tab,c));
        w.d.membership(tab,c);assertTrue(w.d.matches(tab,c));
        w.set("restore","Со звуком");w.toggle("quiet."+c);w.toggle("arch."+c);
        w.send(c,"Друг","Новое");assertTrue(w.flag("arch."+c));
        w.toggle("quiet."+c);w.send(c,"Друг","Привет");assertFalse(w.flag("arch."+c));
    }
    @Test void threadAppearsOnceAndRevocationIsRecursive(){
        String feed=w.create("feeds","Моя лента"),post=w.d.posts("feed").get(0);
        String channel=w.get("origin."+post);w.add("sources."+feed,channel);w.add("sources."+feed,channel);
        String thread=w.d.thread(post);assertEquals(thread,w.d.thread(post));
        String own=w.send(thread,"Я","Моя мысль"),answer=w.send(thread,"Друг","@georgiy секрет");
        w.set("reply."+answer,own);w.d.received(thread,answer);
        assertEquals(List.of(answer),w.d.inbox("answer"));assertEquals(List.of(answer),w.d.inbox("mention"));
        assertEquals(List.of(answer),w.d.inbox(""));assertFalse(w.d.posts(feed).contains(answer));
        w.d.mark(answer,true);
        assertTrue(new Search(w,"секрет",ZoneId.systemDefault()).page("","",0,10).contains(answer));
        w.toggle("revoked."+channel);
        assertTrue(w.d.inbox("").isEmpty());assertTrue(w.d.posts(feed).isEmpty());assertFalse(w.d.saved().contains(answer));
        assertTrue(new Search(w,"секрет",ZoneId.systemDefault()).page("","",0,10).isEmpty());
        assertThrows(IllegalArgumentException.class,()->w.forward(answer,c));
    }
    @Test void quoteDoesNotChangeWhenEditedAndDeletedSourceCannotLeak(){
        String a=w.send(c,"Я","длинное сообщение");w.d.reply(c,a,"сообщение");
        String b=w.send(c,"Я","ответ");w.d.edit(a,"замена");
        assertEquals("сообщение · изменено",w.d.quote(b));assertFalse(w.list("versions."+a).isEmpty());
        w.delete(a);assertFalse(w.d.quote(b).startsWith("сообщение"));
    }
    @Test void multiTagSelectionAndMerge(){
        String a=w.create("tags","Раз"),b=w.create("tags","Два");
        w.add("tags."+m,a);w.add("filterTags",a);w.add("filterTags",b);
        assertTrue(w.d.saved().isEmpty());w.toggle("anyTag");assertEquals(List.of(m),w.d.saved());
        w.d.mergeTag(a,b);assertEquals(List.of(m),w.d.saved());w.d.mergeTag(b,"");
        assertTrue(w.d.saved().contains(m));
    }
    @Test void searchPhraseAuthorDateFileAndTab(){
        w.set("time."+m,""+Instant.parse("2026-12-25T18:00:00Z").toEpochMilli());
        w.set("title."+m,"Мой отчёт по физике");w.create("files."+m,"report.PDF");
        String q="в:Друзья от:@alexander тип:pdf с:2026-12-26 по:2026-12-26 \"отчет по\"";
        assertEquals(List.of(m),new Search(w,q,ZoneId.of("Asia/Irkutsk")).page("","",0,1));
        assertTrue(new Search(w,q,ZoneOffset.UTC).page("","",0,1).isEmpty());
    }
    @Test void scheduledPublicationHasOneIdKeepsDraftAndHidesReviewNotes()throws Exception{
        String id=new Editorial(w).draft(c,"Тема","Содержание");
        w.set("private."+id,"для редакции");w.set("when."+id,"2099-12-21 13:15");w.set("approval."+c,"1");
        Editorial e=new Editorial(w);
        assertThrows(IllegalArgumentException.class,()->e.publish(id));
        e.stage(id,"На согласовании");e.stage(id,"Одобрено");e.stage(id,"В расписании");
        w.set("draft."+c,"Другой текст");w.set("reply."+c,m);w=new Workspace(w.snapshot());
        Editorial after=new Editorial(w);assertEquals(0,after.tick(0));assertEquals(1,after.tick(Long.MAX_VALUE));assertEquals(0,after.tick(Long.MAX_VALUE));
        assertEquals(after.publish(id),w.last(c));assertEquals("",w.get("private."+w.last(c)));
        assertEquals("Другой текст",w.get("draft."+c));assertEquals(m,w.get("reply."+c));
        assertThrows(IllegalArgumentException.class,()->Editorial.instant("2026-03-29 02:10","Europe/Berlin"));
    }
    @Test void localAccountNameDoesNotChangeIdentity(){
        String stable=w.account();w.username("@work_00");assertEquals(stable,w.account());
        assertThrows(IllegalArgumentException.class,()->w.username("MAX"));assertThrows(IllegalArgumentException.class,()->w.username("a,b"));
    }
    @Test void denialWinsForEveryPermission(){
        for(Policy.Right r:Policy.Right.values()){
            assertFalse(Policy.allowed(r.basic,List.of(Policy.Rule.ALLOW,Policy.Rule.DENY)));
            assertEquals(r.basic,Policy.allowed(r.basic,List.of(Policy.Rule.INHERIT)));
        }
    }
    @Test void searchShowsTheActualMatchAndChecksLinkAccess(){
        String body="🎈".repeat(90)+"Отчёт ||скрытый фрагмент||";
        String message=w.send(c,"Я",body);
        var results=new Search(w.snapshotForSearch(),"отчет",ZoneOffset.UTC).results(c,"",0,10);
        assertEquals(1,results.size());var hit=results.get(0);
        assertEquals("Отчёт",hit.match);assertTrue(hit.before.startsWith("…"));assertFalse(hit.after.contains("скрытый"));
        Search link=new Search(w,"photon://message/"+c+"/"+message,ZoneOffset.UTC);
        assertEquals(List.of(message),link.page("","",0,10));
        w.toggle("revoked."+c);assertTrue(link.page("","",0,10).isEmpty());
    }
}
