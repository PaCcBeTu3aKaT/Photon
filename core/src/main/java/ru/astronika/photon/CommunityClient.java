package ru.astronika.photon;

import java.io.*;
import java.net.*;
import java.util.*;

/** Blocking transport. Use only from a worker. Keys belong to the current session, never Workspace. */
public final class CommunityClient {
    private final String key;
    private final URL endpoint;
    public CommunityClient(String base,String key)throws IOException{
        endpoint=new URL(base);
        boolean loopback=endpoint.getProtocol().equals("http")&&endpoint.getHost().equals("127.0.0.1");
        if(!loopback&&!endpoint.getProtocol().equals("https")||endpoint.getUserInfo()!=null||
            !endpoint.getPath().equals("/v1")||endpoint.getQuery()!=null||endpoint.getRef()!=null)
            throw new IOException("Требуется HTTPS и путь /v1 или локальный адрес 127.0.0.1");
        if(!key.matches("[A-Za-z0-9_-]{32,128}"))throw new IOException("Неверный формат ключа");
        this.key=key;
    }
    public Properties call(String command,String... pairs)throws IOException{
        Properties request=new Properties();
        for(int i=0;i<pairs.length;i+=2)request.setProperty(pairs[i],pairs[i+1]);
        request.setProperty("command",command);
        HttpURLConnection conn=(HttpURLConnection)endpoint.openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(5000);conn.setReadTimeout(10000);
        conn.setRequestMethod("POST");conn.setRequestProperty("Authorization","Bearer "+key);
        conn.setRequestProperty("Content-Type","application/octet-stream");conn.setDoOutput(true);
        try{
            try(var out=conn.getOutputStream()){request.store(out,null);}
            int status=conn.getResponseCode();
            if(status!=200)throw new IOException("Сервис "+status+switch(status){
                case 403->" · нет доступа";case 409->" · конфликт";case 429->" · слишком часто";default->"";});
            Properties response=new Properties();
            try(InputStream in=conn.getInputStream()){
                ByteArrayOutputStream body=new ByteArrayOutputStream();byte[] buffer=new byte[8192];
                for(int n;(n=in.read(buffer))!=-1;){if(body.size()+n>4000000)throw new IOException("Слишком большой ответ");body.write(buffer,0,n);}
                response.load(new ByteArrayInputStream(body.toByteArray()));
            }
            return response;
        }finally{conn.disconnect();}
    }
}
