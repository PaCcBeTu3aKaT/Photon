package ru.astronika.photon;

public final class Check {
    @org.junit.jupiter.api.Test public void forwardKeepsUnsentReply() throws Exception {
        Workspace w=new Workspace(null);
        String src=w.last(w.get("current")), dest=w.list("chats").get(1), reply=w.last(dest);
        w.set("draft."+dest,"Несохранённый ответ");
        w.set("reply."+dest,reply);
        String copy=w.forward(src,dest);
        org.junit.jupiter.api.Assertions.assertEquals(w.title(src),w.title(copy));
        org.junit.jupiter.api.Assertions.assertEquals("",w.get("reply."+copy));
        org.junit.jupiter.api.Assertions.assertEquals("Несохранённый ответ",w.get("draft."+dest));
        org.junit.jupiter.api.Assertions.assertEquals(reply,w.get("reply."+dest));
        String sent=w.send(dest,"Я",w.get("draft."+dest));
        org.junit.jupiter.api.Assertions.assertEquals(reply,w.get("reply."+sent));
        org.junit.jupiter.api.Assertions.assertEquals("",w.get("draft."+dest));
        w.switchTo("m");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,()->w.forward(src,dest));
    }
    static int checks;
    static void expect(boolean b){if(!b)throw new AssertionError("Check "+checks);checks++;}
    @org.junit.jupiter.api.Test public void roundTrip()throws Exception{
        Workspace w=new Workspace(null);
        String c=w.get("current"),i=w.send(c,"Я","Сообщение номер два");
        expect(w.messages(c,"НОМЕР","").contains(i));
        expect(w.messages(c,w.time(i,"dd.MM.yyyy"),"").contains(i));
        w.add("saved",i);w.add("saved",i);String tag=w.create("tags","Важное");
        w.add("tags."+i,tag);expect(w.messages("saved","",tag).size()==1);
        for(String g:w.list("tabs")){w.add("group."+g,c);expect(w.chats(g,false,"").contains(c));}
        w.toggle("arch."+c);expect(!w.chats("",false,"").contains(c));expect(w.chats("",true,"").contains(c));
        w.set("draft."+c,"Черновик");w=new Workspace(w.snapshot());
        expect(w.get("draft."+c).equals("Черновик"));expect(w.last(c).equals(i));
        w.switchTo("m");expect(w.title(i).isEmpty());w.switchTo("g");
        w.delete(i);expect(!w.list("saved").contains(i));expect(!w.list("history."+c).contains(i));
        expect(w.messages("feed","","").size()==3);
        String a=w.list("servers").get(1);w.move("servers",a,w.list("servers").get(0));expect(w.list("servers").get(0).equals(a));
        System.out.println("CORE_OK "+checks);
    }
}
