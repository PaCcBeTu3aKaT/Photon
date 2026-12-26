package ru.astronika.photon;

import com.sun.net.httpserver.*;
import java.net.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.sql.*;

/** Restricted development endpoint. No default credentials or external bind. */
public final class CommunityServer implements AutoCloseable {
    private final HttpServer http;
    private final ExecutorService pool=Executors.newFixedThreadPool(4);
    private final ScheduledExecutorService scheduler=Executors.newSingleThreadScheduledExecutor();
    private final Map<String,String> identities;
    private final CommunityStore store;
    CommunityServer(Path database,int port,Map<String,String> identities)throws Exception{
        if(identities.isEmpty())throw new IllegalArgumentException("Задайте PHOTON_KEYS");
        for(var e:identities.entrySet()){
            if(!e.getKey().matches("[A-Za-z0-9_-]{32,128}")||!e.getValue().matches("[a-z][a-z0-9_]{2,31}"))
                throw new IllegalArgumentException("Проверьте PHOTON_KEYS");
        }
        this.identities=Map.copyOf(identities);
        store=new CommunityStore(database);
        http=HttpServer.create(new InetSocketAddress("127.0.0.1",port),16);
        http.createContext("/v1",this::handle);http.setExecutor(pool);http.start();
        scheduler.scheduleWithFixedDelay(()->{
            try{store.publishDue(System.currentTimeMillis());}
            catch(SQLException|RuntimeException ex){System.err.println("Ошибка планировщика публикаций · "+ex.getClass().getSimpleName());}
        },1,2,TimeUnit.SECONDS);
    }
    String endpoint(){return "http://127.0.0.1:"+http.getAddress().getPort()+"/v1";}
    private void handle(HttpExchange exchange)throws IOException{
        try(exchange){
            if(!exchange.getRequestMethod().equals("POST")||!exchange.getRequestURI().toString().equals("/v1")){
                exchange.sendResponseHeaders(404,-1);return;
            }
            String auth=exchange.getRequestHeaders().getFirst("Authorization");
            String user=auth!=null&&auth.startsWith("Bearer ")?identities.get(auth.substring(7)):null;
            if(user==null){exchange.sendResponseHeaders(401,-1);return;}
            byte[] data=exchange.getRequestBody().readNBytes(65537);
            if(data.length>65536){exchange.sendResponseHeaders(413,-1);return;}
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            try{
                Properties p=new Properties();p.load(new ByteArrayInputStream(data));
                store.execute(user,p).store(body,null);
            }catch(CommunityStore.Reject ex){exchange.sendResponseHeaders(ex.status,-1);return;}
            catch(IllegalArgumentException ex){exchange.sendResponseHeaders(400,-1);return;}
            catch(SQLException ex){exchange.sendResponseHeaders(500,-1);return;}
            exchange.getResponseHeaders().set("Content-Type","application/octet-stream");
            exchange.getResponseHeaders().set("Cache-Control","no-store");
            exchange.sendResponseHeaders(200,body.size());body.writeTo(exchange.getResponseBody());
        }
    }
    public void close()throws SQLException{scheduler.shutdownNow();http.stop(0);pool.shutdownNow();store.close();}
    public static void main(String[] args)throws Exception{
        Map<String,String> keys=new HashMap<>();
        for(String line:System.getenv().getOrDefault("PHOTON_KEYS","").split(",")){
            String[] pair=line.split(":",2);
            if(pair.length!=2||keys.put(pair[1],pair[0])!=null)throw new IllegalArgumentException("PHOTON_KEYS должен содержать имя:ключ через запятую");
        }
        Path db=Path.of(System.getProperty("user.home"),".photon","service.db");
        Files.createDirectories(db.getParent());
        CommunityServer server=new CommunityServer(db,args.length==0?8714:Integer.parseInt(args[0]),keys);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{try{server.close();}catch(SQLException ignored){}}));
        System.out.println("Photon · "+server.endpoint());
    }
}
