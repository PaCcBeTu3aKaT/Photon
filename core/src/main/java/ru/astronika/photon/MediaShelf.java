package ru.astronika.photon;

import java.util.*;

/** Account-local sticker and GIF collections. A file can belong to several packs. */
public final class MediaShelf {
    public static final String ALL="Все",RECENT="Недавние",FAVORITE="Любимые";
    private final Workspace w;
    private final String type,library,packs;
    public MediaShelf(Workspace w,String type){
        if(!type.equals("Стикеры")&&!type.equals("GIF"))throw new IllegalArgumentException("Тип медиа");
        this.w=w;this.type=type;library="library."+type;packs="packs."+type;
    }
    public String create(String name){
        if(name.trim().isEmpty())throw new IllegalArgumentException("Введите название");
        String id=w.create(packs,name);w.set("creator."+id,w.get("name"));return id;
    }
    public String add(String name,String path,String pack){
        if(!path.matches("[0-9a-f-]{36}[.]bin")||name.trim().isEmpty())throw new IllegalArgumentException("Файл недоступен");
        String file=w.create(library,name);w.set("file."+file,path);w.set("kind."+file,type);
        if(w.list(packs).contains(pack))w.add("pack."+pack,file);
        return file;
    }
    public void keep(String message,String file){
        if(!w.d.accessible(message)||!w.list("files."+message).contains(file)||
            !type.equals(w.value("kind."+file,w.get("media."+message)))&&!(type.equals("Стикеры")&&w.get("media."+message).equals(type))||
            w.flag("noCopy."+w.d.root(w.get("origin."+message))))throw new IllegalArgumentException("Копирование запрещено");
        w.add(library,file);
    }
    public void forget(String file){
        w.remove(library,file);w.remove("recent."+type,file);
        for(String pack:w.list(packs))w.remove("pack."+pack,file);
        if(!w.list("library.GIF").contains(file)&&!w.list("library.Стикеры").contains(file))w.remove("favoriteFiles",file);
        w.releaseFile(file);
    }
    public List<String> groups(){
        List<String> out=new ArrayList<>(Arrays.asList(ALL,RECENT,FAVORITE));
        for(String pack:w.list(packs))if(!w.flag("archived."+pack))out.add(pack);
        return out;
    }
    public List<String> find(String group,String query){
        Set<String> all=new LinkedHashSet<>(w.list(library)),hidden=new HashSet<>(),visible=new HashSet<>();
        Map<String,String> labels=new HashMap<>();
        for(String pack:w.list(packs)){
            boolean archived=w.flag("archived."+pack);
            for(String file:w.list("pack."+pack)){
                if(archived)hidden.add(file);
                else{visible.add(file);labels.merge(file,w.title(pack),(a,b)->a+" "+b);}
            }
        }
        hidden.removeAll(visible);all.removeAll(hidden);
        List<String> result=switch(group){
            case ALL -> new ArrayList<>(all);
            case RECENT -> w.list("recent."+type);
            case FAVORITE -> w.list("favoriteFiles");
            default -> w.list(packs).contains(group)&&!w.flag("archived."+group)?w.list("pack."+group):new ArrayList<>();
        };
        if(group.equals(ALL))Collections.reverse(result);
        String q=Search.norm(query.trim());
        result.removeIf(id->!all.contains(id)||w.get("file."+id).isEmpty()||
            !q.isEmpty()&&!Search.norm(w.title(id)+" "+w.get("keywords."+id)+" "+labels.getOrDefault(id,"")).contains(q));
        return result;
    }
    public String send(String c,String file){
        if(!w.d.writable(c)||!find(ALL,"").contains(file))throw new IllegalArgumentException("Файл или чат недоступен");
        String draft=w.get("draft."+c);
        String m=w.send(c,"Я",w.title(file));
        w.set("draft."+c,draft);w.add("files."+m,file);w.set("media."+m,type);w.first("recent."+type,file,48);
        return m;
    }
}
