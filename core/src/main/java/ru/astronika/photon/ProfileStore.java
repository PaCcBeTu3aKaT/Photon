package ru.astronika.photon;

import java.io.*;
import java.util.*;
import java.nio.file.*;

/** Separate stores per stable account ID. The old snapshot remains authoritative
 * until all account databases have been written and the index commits. */
public final class ProfileStore implements Workspace.Store {
    public interface Factory { Workspace.Store open(String account)throws Exception; }
    private final Workspace.Store index;
    private final Factory factory;
    private final Map<String,Properties> written=new HashMap<>();
    private final Map<String,Workspace.Store> stores=new HashMap<>();
    public ProfileStore(Workspace.Store index,Factory factory){this.index=index;this.factory=factory;}
    private File mediaRoot;
    public ProfileStore withMedia(File root){mediaRoot=root;return this;}
    private static Set<String> mediaNames(Properties part,String id){
        Set<String> names=new HashSet<>();
        for(String key:part.stringPropertyNames())if(key.startsWith(id+".")){
            String local=key.substring(id.length()+1);
            if(local.matches("(?:audio|video|file|banner|avatar)(?:[.].*)?")){
                String name=part.getProperty(key);
                if(name.matches("(?:[a-f0-9-]{36}[.](?:png|bin)|(?:circle|voice)--?[0-9]+[.](?:mp4|wav|m4a))"))names.add(name);
            }
        }
        return names;
    }
    private void prune(String id,Properties old,Properties next){
        if(mediaRoot==null||old==null)return;
        Set<String> unused=mediaNames(old,id);
        unused.removeAll(mediaNames(next,id));
        for(String file:unused)try{
            Path path=directory(mediaRoot,id).toPath().resolve(file);
            if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))Files.deleteIfExists(path);
        }catch(IOException ex){System.err.println("Не удалось удалить неиспользуемое вложение");}
    }
    static String check(String id)throws IOException{
        if(!id.matches("[a-zA-Z0-9_-]{1,64}"))throw new IOException("Некорректный ID аккаунта");
        return id;
    }
    private Workspace.Store profile(String id)throws Exception{
        if(!stores.containsKey(id))stores.put(id,factory.open(check(id)));
        return stores.get(id);
    }
    private static Properties decode(byte[] bytes)throws IOException{
        Properties p=new Properties();p.load(new ByteArrayInputStream(bytes));return p;
    }
    private static Set<String> accounts(Properties p)throws IOException{
        Set<String> ids=new LinkedHashSet<>();
        for(String id:p.getProperty("accounts","").split(","))if(!ids.add(check(id)))throw new IOException("Повтор ID");
        if(!ids.contains(p.getProperty("current","g")))throw new IOException("Неизвестный аккаунт");
        return ids;
    }
    @Override public synchronized byte[] read()throws Exception{
        byte[] raw=index.read();if(raw==null)return null;
        Properties state=decode(raw);Set<String> ids=accounts(state);
        if("1".equals(state.getProperty("format")))return raw;
        if(!"profiles-1".equals(state.getProperty("format")))throw new IOException("Неизвестная версия хранилища");
        for(String id:ids){
            byte[] data=profile(id).read();if(data==null)throw new IOException("База профиля недоступна");
            Properties part=decode(data);
            if(!id.equals(part.getProperty("owner")))throw new IOException("База другого профиля");
            for(String key:part.stringPropertyNames())if(key.startsWith(id+"."))state.setProperty(key,part.getProperty(key));
            written.put(id,part);
        }
        state.setProperty("format","1");return Workspace.encode(state);
    }
    @Override public synchronized void write(byte[] raw)throws Exception{
        Properties all=decode(raw),header=new Properties();
        if(!"1".equals(all.getProperty("format")))throw new IOException("Некорректный снимок");
        Set<String> ids=accounts(all);
        for(String id:ids){
            Properties part=new Properties();part.setProperty("owner",id);
            for(String key:all.stringPropertyNames())if(key.startsWith(id+"."))part.setProperty(key,all.getProperty(key));
            if(!part.equals(written.get(id))){
                profile(id).write(Workspace.encode(part));
                Properties previous=written.put(id,part);
                prune(id,previous,part);
            }
        }
        header.setProperty("format","profiles-1");header.setProperty("accounts",all.getProperty("accounts"));
        header.setProperty("current",all.getProperty("current","g"));
        index.write(Workspace.encode(header));
    }
    public static File directory(File root,String account)throws IOException{
        Path path=root.toPath().resolve("media-"+check(account));
        if(Files.isSymbolicLink(path))throw new IOException("Ссылка вместо каталога профиля");
        return Files.createDirectories(path).toFile();
    }
    public static void migrateMedia(Workspace w,File root)throws IOException{
        Properties all=w.copyState();
        for(String id:w.accounts()){
            File dir=directory(root,id);
            Set<String> names=new HashSet<>();
            for(String key:all.stringPropertyNames())if(key.startsWith(id+".")){
                String local=key.substring(id.length()+1);
                if(local.equals("custom"))names.addAll(Arrays.asList(all.getProperty(key).split(",")));
                if(local.matches("(?:audio|video|file|banner|avatar)(?:[.].*)?"))names.add(all.getProperty(key));
            }
            for(String file:names){
                if(!file.matches("(?:custom-[a-f0-9-]{36}|[a-f0-9-]{36}[.](?:png|bin)|(?:circle|voice)--?[0-9]+[.](?:mp4|wav|m4a))"))continue;
                Path old=root.toPath().resolve(file),target=dir.toPath().resolve(file);
                if(!Files.exists(target)&&Files.isRegularFile(old,LinkOption.NOFOLLOW_LINKS))Files.move(old,target);
            }
        }
    }
}
