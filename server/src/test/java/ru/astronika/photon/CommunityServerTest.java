package ru.astronika.photon;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class CommunityServerTest {
    @TempDir Path temp;
    final String a=UUID.randomUUID().toString(),b=UUID.randomUUID().toString(),c=UUID.randomUUID().toString();
    CommunityClient owner,friend,other;
    CommunityServer server;
    String space;
    void start()throws Exception{
        server=new CommunityServer(temp.resolve("server.db"),0,Map.of(a,"anna",b,"boris",c,"cat"));
        owner=new CommunityClient(server.endpoint(),a);friend=new CommunityClient(server.endpoint(),b);other=new CommunityClient(server.endpoint(),c);
    }
    @BeforeEach void init()throws Exception{
        start();space=owner.call("create","title","Фотон").getProperty("space");
    }
    @AfterEach void close()throws Exception{server.close();}
    Properties as(CommunityClient client,String command,String... args)throws IOException{
        var all=new ArrayList<>(List.of("space",space));all.addAll(List.of(args));
        return client.call(command,all.toArray(String[]::new));
    }
    String invite()throws Exception{return as(owner,"invite").getProperty("invite");}
    void join()throws Exception{as(friend,"join","invite",invite());}
    void denied(CommunityClient client,String command,String... args){
        assertTrue(assertThrows(IOException.class,()->as(client,command,args)).getMessage().contains("403"),command);
    }
    String send(CommunityClient client,String text)throws IOException{return as(client,"send","nonce",UUID.randomUUID().toString(),"text",text).getProperty("msg");}
    @Test void authenticationPreviewConsumptionAndRevocation()throws Exception{
        assertThrows(IOException.class,()->new CommunityClient(server.endpoint(),"x".repeat(36)).call("me"));
        assertThrows(IOException.class,()->new CommunityClient("http://example.org/v1",a));
        String token=invite();
        assertNull(as(friend,"preview","invite",token).getProperty("space"));
        denied(friend,"history");as(friend,"join","invite",token);denied(other,"join","invite",token);
        String two=invite();as(owner,"revoke","invite",two);denied(other,"join","invite",two);
        assertEquals("3",as(friend,"rooms").getProperty("count"));
        assertEquals("0",as(other,"spaces").getProperty("count"));
    }
    @Test void concurrentSendDeduplicatesAndSurvivesRestart()throws Exception{
        join();
        try(var tasks=Executors.newFixedThreadPool(3)){
            Set<String> ids=new HashSet<>();List<Future<String>> all=new ArrayList<>();
            for(int i=0;i<6;i++)all.add(tasks.submit(()->as(friend,"send","nonce","unique","text","Привет").getProperty("msg")));
            for(var f:all)ids.add(f.get());assertEquals(1,ids.size());
        }
        assertTrue(assertThrows(IOException.class,()->as(friend,"send","nonce","unique","text","другое")).getMessage().contains("409"));
        server.close();start();
        assertEquals("Привет",as(owner,"history").getProperty("0.body"));
        assertEquals("1",as(owner,"history").getProperty("count"));
    }
    @Test void denyRoleOverridesAndNoSelfPromotion()throws Exception{
        join();
        String role=as(owner,"role","title","Редактор","rank","10").getProperty("role");
        denied(friend,"assign","role",role,"target","boris");
        denied(friend,"rule","subject","boris","scope","*","right","ROLES","decision","ALLOW");
        denied(friend,"send","room","news","text","Запись","nonce","a");
        as(owner,"assign","role",role,"target","boris");
        as(owner,"rule","subject",role,"scope","*","right","PUBLISH","decision","ALLOW");
        as(friend,"send","room","news","text","Запись","nonce","a");
        as(owner,"rule","subject","boris","scope","news","right","PUBLISH","decision","DENY");
        denied(friend,"send","room","news","text","Обход","nonce","b");
        as(owner,"rule","subject","boris","scope","default","right","READ","decision","DENY");
        assertEquals("0",as(friend,"rooms").getProperty("count"));
        denied(friend,"history");denied(friend,"find","query","Запись");
    }
    @Test void threadsVotesPinsAndEdits()throws Exception{
        join();String id=send(owner,"Пробный отчёт");
        for(int i=0;i<2;i++)as(friend,"react","msg",id,"emoji","🔥","add","1");
        assertEquals("1",as(owner,"votes","msg",id).getProperty("0.total"));
        as(friend,"react","msg",id,"emoji","👍");
        assertEquals("2",as(owner,"votes","msg",id).getProperty("count"));
        as(friend,"react","msg",id,"emoji","🔥","add","0");
        assertEquals("1",as(owner,"votes","msg",id).getProperty("count"));
        denied(friend,"pin","msg",id);as(owner,"pin","msg",id);
        assertEquals("1",as(friend,"pins").getProperty("count"));
        assertEquals(id,as(friend,"find","query","ОТЧЕТ").getProperty("0.seq"));
        as(friend,"send","thread",id,"reply",id,"nonce","answer","text","Ответ");
        assertEquals("1",as(owner,"history").getProperty("0.replies"));
        assertEquals("Ответ",as(owner,"history","thread",id).getProperty("0.body"));
        denied(friend,"edit","msg",id,"text","Подмена");denied(friend,"delete","msg",id);
        as(owner,"edit","msg",id,"text","Правка");
        assertEquals("Правка",as(friend,"history").getProperty("0.body"));
        as(friend,"save","msg",id);assertEquals("0",as(owner,"saved").getProperty("count"));
        assertEquals("1",as(friend,"saved").getProperty("count"));
        as(owner,"delete","msg",id);assertEquals("0",as(friend,"saved").getProperty("count"));
        denied(friend,"votes","msg",id);
    }
    @Test void banRevokesAllReadsAndRequests()throws Exception{
        join();String id=send(owner,"Сообщение");
        as(owner,"ban","target","boris");
        for(String verb:List.of("history","rooms","send","react","members","role","assign","rule","audit","invite","revoke","pins","saved","find","delete","edit","votes","pin","save","settings","transfer","lock","addRoom"))
            denied(friend,verb,"msg",id);
        denied(friend,"join","invite",invite());as(friend,"appeal","text","Ошибка");
        assertEquals("Ошибка",as(owner,"appeals").getProperty("0.reason"));
        as(owner,"unban","target","boris");denied(friend,"history");join();
        assertEquals("1",as(friend,"history").getProperty("count"));
    }
    @Test void approvalRateLimitTimeoutAndLock()throws Exception{
        as(owner,"settings","approval","1","slow","60","history","0");send(owner,"до входа");
        join();denied(friend,"history");as(owner,"approve","target","boris");
        assertEquals("0",as(friend,"history").getProperty("count"));
        send(friend,"Раз");
        assertTrue(assertThrows(IOException.class,()->send(friend,"Два")).getMessage().contains("429"));
        as(owner,"timeout","target","boris","seconds","90");denied(friend,"send","text","Три","nonce","3");
        as(owner,"lock");denied(owner,"send","text","Закрыто","nonce","4");
        assertTrue(Integer.parseInt(as(owner,"audit").getProperty("count"))>4);
    }
    @Test void ownerCanInspectRoleInheritanceAndTransferOnlyWithConfirmation()throws Exception{
        join();
        String id=as(owner,"role","title","Автор","rank","7","color","#FF9000").getProperty("role");
        as(owner,"assign","role",id,"target","boris");
        Properties roles=as(owner,"roles","target","boris");
        assertEquals("1",roles.getProperty("0.assigned"));assertEquals("#FF9000",roles.getProperty("0.color"));
        denied(friend,"roles");denied(friend,"permissions","subject","boris","scope","main");
        as(owner,"rule","subject",id,"scope","default","right","WRITE","decision","DENY");
        Properties result=as(owner,"permissions","subject","boris","scope","main");
        assertEquals("INHERIT",result.getProperty("WRITE"));assertEquals("false",result.getProperty("effective.WRITE"));
        as(owner,"rule","subject","boris","scope","main","right","WRITE","decision","ALLOW");
        assertEquals("false",as(owner,"permissions","subject","boris","scope","main").getProperty("effective.WRITE"));
        denied(friend,"send","text","Нет","nonce","unique");
        denied(owner,"transfer","target","boris","confirm","anna");
        as(owner,"transfer","target","boris","confirm","boris");denied(owner,"settings");
        assertEquals("true",as(friend,"rooms").getProperty("owner"));
        assertNotNull(send(friend,"Права владельца"));
    }
    @Test void threadCannotChangePublicationRights()throws Exception{
        join();
        as(owner,"rule","subject","boris","scope","news","right","PUBLISH","decision","ALLOW");
        String post=as(friend,"send","room","news","nonce","post","text","Текст").getProperty("msg");
        as(owner,"rule","subject","boris","scope","news","right","PUBLISH","decision","DENY");
        denied(friend,"edit","room","news","msg",post,"thread",post,"text","Правка");
        String id=as(friend,"send","room","news","thread",post,"nonce","answer","text","Реплика").getProperty("msg");
        as(friend,"edit","room","news","msg",id,"thread",post,"text","Правка");
        as(owner,"rule","subject","boris","scope","news","right","THREAD","decision","DENY");
        assertEquals("false",as(friend,"history","room","news","thread",post).getProperty("writable"));
        denied(friend,"edit","room","news","msg",id,"thread",post,"text","Ещё");
        as(owner,"ban","target","boris");
        assertEquals(space,friend.call("blocked").getProperty("0.space"));
        assertEquals("0",other.call("blocked").getProperty("count"));
        as(friend,"appeal","text","Прошу проверить");assertEquals("1",friend.call("blocked").getProperty("0.appealed"));
    }
    @Test void networkStudioApprovalPrivacyAndRestart()throws Exception{
        join();as(other,"join","invite",invite());
        String id=as(friend,"postCreate","room","news","text","Анонс").getProperty("post");
        assertEquals("0",as(owner,"studio","room","news").getProperty("count"));
        as(friend,"postSubmit","room","news","post",id,"version","1");
        assertEquals("0",as(other,"studio","room","news").getProperty("count"));
        denied(friend,"postReview","room","news","post",id,"approve","1","version","2");
        as(owner,"postReview","room","news","post",id,"version","2","approve","1","note","не для подписчиков");
        assertEquals("",as(friend,"studio","room","news").getProperty("0.note"));
        assertTrue(assertThrows(IOException.class,()->as(friend,"postReturn","room","news","post",id,"version","2")).getMessage().contains("409"));
        denied(friend,"postSchedule","room","news","post",id,"version","3");
        as(owner,"postSchedule","room","news","post",id,"version","3","due","0");
        server.close();start();
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        Properties history=as(other,"history","room","news");
        while(history.getProperty("count").equals("0")&&System.nanoTime()<deadline){
            Thread.sleep(100);history=as(other,"history","room","news");
        }
        assertEquals("Анонс",history.getProperty("0.body"));
        assertFalse(history.toString().contains("не для подписчиков"));
        assertEquals("published",as(owner,"studio","room","news").getProperty("0.state"));
        server.close();start();
        assertEquals("1",as(other,"history","room","news").getProperty("count"));
        as(owner,"delete","room","news","msg",history.getProperty("0.seq"));
        assertEquals("",as(friend,"studio","room","news").getProperty("0.body"));
    }
    @Test void permissionChangeStopsScheduledPost()throws Exception{
        join();
        as(owner,"rule","subject","boris","scope","news","right","PUBLISH","decision","ALLOW");
        String id=as(friend,"postCreate","room","news","text","Отложено").getProperty("post");
        as(friend,"postSubmit","room","news","post",id,"version","1");
        as(owner,"postReview","room","news","post",id,"version","2","approve","1");
        long due=System.currentTimeMillis()+60000;
        as(friend,"postSchedule","room","news","post",id,"version","3","due",""+due);
        as(owner,"rule","subject","boris","scope","news","right","PUBLISH","decision","DENY");
        server.close();
        try(var store=new CommunityStore(temp.resolve("server.db"))){
            store.publishDue(due-1);store.publishDue(due);store.publishDue(due+1);
        }
        start();assertEquals("0",as(owner,"history","room","news").getProperty("count"));
        assertEquals("review",as(owner,"studio","room","news").getProperty("0.state"));
    }
}
