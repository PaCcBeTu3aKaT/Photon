package ru.astronika.photon;

import java.time.*;
import java.util.*;
import java.util.function.*;

/** Shared commands. The clients own their view hierarchy, input and navigation stack. */
public class Pages {
    public interface Host {
        void show(Supplier<Page> page);
        void input(String name,String value,Consumer<String> done);
        void confirm(String question,Runnable yes);
        void open(String c,String m);
        void export(String file,String text);
        void archive(SavedExport archive);
        void copy(String text);
        void refresh();
        void close();
        void search(String scope,String text);
        void picture(String key);
        void attachDraft(String id);
        void previewDraft(String id,boolean phone);
        void qr(String address);
    }
    public static final class Entry {
        public final String text;
        public final Runnable action;
        Entry(String text,Runnable action){this.text=text;this.action=action;}
    }
    public static final class Page {
        public final String title;
        public final List<Entry> rows=new ArrayList<>();
        Page(String name){title=name;}
        public Page add(String text,Runnable action){rows.add(new Entry(text,action));return this;}
        public Page note(String text){return add(text,null);}
    }
    public final Workspace w;
    final Host ui;
    final Discussions d;
    final Editorial ed;
    public Pages(Workspace w,Host host){this.w=w;ui=host;d=w.d;ed=new Editorial(w);}
    Page page(String name){return new Page(name);}
    void change(Runnable r){r.run();ui.refresh();}
    void ask(String title,String old,Consumer<String> done){
        ui.input(title,old,s->change(()->done.accept(s.trim())));
    }
    void sub(Page p,String name,Supplier<Page> body){p.add(name+"  ›",()->ui.show(body));}
    void edit(Page p,String label,String key){
        p.add(label+"   "+Discussions.excerpt(w.get(key)),()->ask(label,w.get(key),s->w.set(key,s)));
    }
    void toggle(Page p,String label,String key){p.add((w.flag(key)?"✓   ":"○   ")+label,()->change(()->w.toggle(key)));}
    void member(Page p,String label,String list,String id){p.add((w.list(list).contains(id)?"✓   ":"○   ")+label,()->change(()->w.flip(list,id)));}
    void options(Page p,String label,String key,String... choices){
        p.add(label+"   ·   "+w.value(key,choices[0]),()->change(()->w.set(key,choices[(Arrays.asList(choices).indexOf(w.value(key,choices[0]))+1)%choices.length])));
    }
    void move(Page p,String list,String id){
        sub(p,"Переместить",()->{
            Page choose=page("Поставить перед");
            for(String other:w.list(list))if(!id.equals(other))choose.add(w.title(other),()->change(()->w.move(list,id,other)));
            return choose.add("В конец",()->change(()->{w.remove(list,id);w.add(list,id);}));
        });
    }
    String summary(String m){return w.time(m,"dd.MM HH:mm")+"   "+w.get("author."+m)+"   "+Discussions.excerpt(Markup.preview(w,w.title(m)));}
    Page list(String title,List<String> items,Consumer<String> select){
        Page p=page(title);for(String id:items)p.add(w.title(id),()->select.accept(id));return p;
    }
    public Page home(){
        Page p=page("Фотон");
        p.add("Поиск по сообщениям",()->ui.search("",""));
        sub(p,"Входящие",()->inbox(""));sub(p,"Контакты и запросы",this::contacts);
        sub(p,"Подборки и архив",this::organize);sub(p,"Ленты сообществ",this::feeds);
        sub(p,"Избранное и метки",this::saved);sub(p,"Запланировано",()->queue(""));
        sub(p,"Профиль",this::profile);
        sub(p,"Наборы стикеров",()->packs("Стикеры"));sub(p,"Коллекции GIF",()->packs("GIF"));
        sub(p,"Сохранённые запросы",()->list("Запросы",w.list("queries"),id->ui.search(w.get("scope."+id),w.title(id))));
        toggle(p,"Скрыть входящие на панели","hideInbox");
        options(p,"Тон кожи · 0 по умолчанию","tone","0","1","2","3","4","5");
        toggle(p,"Сначала популярные реакции","popular");
        toggle(p,"Отправлять по Ctrl + Enter","ctrlEnter");
        options(p,"Скорость голоса","speed","1","1.25","1.5","2","0.5","0.75");
        return p;
    }
    public Page packs(String type){
        Page p=page(type);MediaShelf shelf=new MediaShelf(w,type);
        p.add("+ Создать набор",()->ask("Название","",shelf::create));
        toggle(p,"Отправлять без подтверждения","instant."+type);
        for(String pack:w.list("packs."+type))sub(p,(w.flag("archived."+pack)?"Архив · ":"")+w.title(pack)+"   "+w.list("pack."+pack).size(),()->{
            Page card=page(w.title(pack)).note("Автор · "+w.get("creator."+pack));
            edit(card,"Название","title."+pack);toggle(card,"Архив","archived."+pack);move(card,"packs."+type,pack);
            card.note("В наборе");
            for(String f:w.list("pack."+pack))sub(card,w.title(f),()->asset(type,f));
            sub(card,"Добавить из библиотеки",()->{
                Page items=page("Состав набора");
                for(String f:w.list("library."+type))member(items,w.title(f),"pack."+pack,f);
                return items;
            });
            return card;
        });
        return p;
    }
    public Page asset(String type,String file){
        if(!w.list("library."+type).contains(file))return page("Убрано из библиотеки");
        Page p=page(w.title(file));member(p,"Любимое","favoriteFiles",file);
        edit(p,"Эмодзи и ключевые слова","keywords."+file);
        p.add("+ Новый набор",()->ask("Название","",s->w.add("pack."+new MediaShelf(w,type).create(s),file)));
        for(String pack:w.list("packs."+type)){
            member(p,w.title(pack),"pack."+pack,file);
            if(w.list("pack."+pack).contains(file))move(p,"pack."+pack,file);
        }
        return p.add("Убрать из библиотеки",()->ui.confirm("Убрать из наборов? Сообщения сохранятся.",()->change(()->new MediaShelf(w,type).forget(file))));
    }
    public Page profile(){
        Page p=page("Мой профиль").note("ID   "+w.account());
        p.add("@"+w.get("user"),()->ask("Публичный адрес",w.get("user"),w::username));
        p.add("QR профиля",()->ui.qr("photon://user/"+w.get("user")));
        p.add("Аватар",()->ui.picture("avatar"));p.add("Баннер",()->ui.picture("banner"));
        options(p,"Присутствие","presence","В сети","Неактивен","Не беспокоить","Невидимый");
        String[] fields={"name","surname","nickname","bio","pronouns","links","status"};
        String[] names={"Имя","Фамилия","Ник","О себе","Местоимения","Ссылки","Статус"};
        for(int i=0;i<fields.length;i++){
            edit(p,names[i],fields[i]);options(p,"Видимость · "+names[i],"privacy."+fields[i],"Все","Контакты","Участники","Никто");
        }
        edit(p,"Статус до (гггг-мм-дд чч:мм)","statusEnd");edit(p,"Цвет карточки (#RRGGBB)","profileColor");
        for(String viewer:new String[]{"Контакты","Участники","Незнакомец"})sub(p,"Как видят · "+viewer,()->{
            Page preview=page("@"+w.get("user"));
            for(int i=0;i<fields.length;i++){
                String scope=w.value("privacy."+fields[i],"Все");
                if(fields[i].equals("status")&&!w.get("statusEnd").isEmpty()&&Editorial.instant(w.get("statusEnd"),ZoneId.systemDefault().getId())<=System.currentTimeMillis())continue;
                if((scope.equals("Все")||scope.equals(viewer))&&!w.get(fields[i]).isEmpty())preview.note(names[i]+"   "+w.get(fields[i]));
            }
            return preview;
        });
        return p;
    }
    public Page contacts(){
        Page p=page("Контакты и запросы");
        p.add("Добавить по @адресу",()->ask("Имя пользователя","",s->{
            String handle="@"+s.replaceFirst("^@","");
            if(!handle.matches("@[A-Za-z][A-Za-z0-9_]{2,31}"))throw new IllegalArgumentException("Некорректный адрес");
            for(String c:w.list("chats"))if(handle.equalsIgnoreCase(w.get("handle."+c))){w.set("removed."+c,"");return;}
            String c=w.chat(handle,"Контакт");w.set("handle."+c,handle);
        }));
        options(p,"Кто может звонить","calls","Все","Контакты","Никто");
        options(p,"Приглашения в группы","invites","Все","Контакты","Никто");
        List<String> contacts=w.list("chats");
        contacts.sort(Comparator.comparing(c->!w.flag("important."+c)));
        for(String c:contacts)if(w.get("type."+c).equals("Контакт")&&d.visible(c)&&!w.flag("removed."+c))
            sub(p,(w.flag("requests."+c)?"Запрос · ":"")+w.title(c)+"  "+w.get("handle."+c),()->contact(c));
        return p;
    }
    public Page contact(String c){
        Page p=page(w.title(c));
        p.add("Открыть",()->ui.open(c,""));edit(p,"Локальное имя","title."+c);
        if(!w.get("handle."+c).isEmpty()){
            p.add("Копировать адрес",()->ui.copy(w.get("handle."+c)));
            p.add("QR профиля",()->ui.qr("photon://user/"+w.get("handle."+c).replace("@","")));
        }
        if(w.flag("requests."+c)){
            p.add("Принять",()->change(()->w.set("requests."+c,"")));
            p.add("Отклонить",()->change(()->w.set("removed."+c,"1")));
        }
        toggle(p,"Любимый контакт","important."+c);toggle(p,"Без уведомлений","quiet."+c);
        toggle(p,"Блокировка","blocked."+c);toggle(p,"Убрать из контактов","removed."+c);
        p.add("Сохранить жалобу локально",()->ask("Причина","",s->w.create("reports."+c,s)));
        return p;
    }
    public Page organize(){
        Page p=page("Подборки и архив");
        options(p,"Возвращать из архива","restore","Никогда","Всегда","Со звуком");
        options(p,"Архив","archivePosition","Сверху","Снизу","Скрыт");
        options(p,"Все чаты","order.","Вручную","Имя","Активность","Непрочитанные");
        sub(p,"Выбрать несколько чатов",this::bulk);
        p.add("+ Подборка",()->ask("Название","",name->w.create("tabs",name)));
        for(String t:w.list("tabs"))sub(p,w.title(t),()->tab(t));
        for(String key:new String[]{"folders","serverFolders","servers","short"}){
            p.note(switch(key){case "folders"->"Папки";case "serverFolders"->"Папки серверов";case "servers"->"Серверы";default->"Ярлыки";});
            for(String id:w.list(key))sub(p,d.path(id),()->{
                Page x=page(d.path(id));move(x,key,id);
                if(key.equals("short"))x.add("Убрать",()->{w.remove(key,id);ui.close();});
                else edit(x,"Название","title."+id);
                if(key.equals("folders")||key.equals("serverFolders")){
                    x.add("Расформировать без удаления истории",()->{
                        for(String c:w.list(key.equals("folders")?"chats":"servers")){
                            String k=(key.equals("folders")?"folder.":"sf.")+c;if(w.get(k).equals(id))w.set(k,"");
                        }
                        w.remove(key,id);ui.close();
                    });
                }
                return x;
            });
        }
        return p;
    }
    Page bulk(){
        Page p=page("Выбрано  "+w.list("bulk").size());
        for(String action:new String[]{"В архив","Восстановить","Без уведомлений","Включить уведомления","Убрать из папки"})
            p.add(action,()->change(()->{
                for(String c:w.list("bulk"))switch(action){
                    case "В архив" -> w.set("arch."+c,"1");
                    case "Восстановить" -> w.set("arch."+c,"");
                    case "Убрать из папки" -> w.set("folder."+c,"");
                    default -> w.set("quiet."+c,action.startsWith("Без")?"1":"");
                }
            }));
        for(String f:w.list("folders"))p.add("В папку · "+w.title(f),()->change(()->{for(String c:w.list("bulk"))w.set("folder."+c,f);}));
        p.add("Снять выбор",()->change(()->w.set("bulk","")));
        for(String c:w.list("chats"))if(d.visible(c))member(p,w.title(c),"bulk",c);
        return p;
    }
    public Page tab(String t){
        Page p=page(w.title(t));edit(p,"Название","title."+t);
        options(p,"Правило","rule."+t,"Вручную","Контакт","Канал","Группа","Непрочитанные","Упоминания","Важное","По названию");
        edit(p,"Подстрока","pattern."+t);edit(p,"Значок","icon."+t);edit(p,"Цвет (#RRGGBB)","color."+t);
        options(p,"Сортировка","order."+t,"Вручную","Имя","Активность","Непрочитанные");
        toggle(p,"Без счётчика","noCount."+t);move(p,"tabs",t);
        for(String c:w.list("top."+t))sub(p,"Закреплено · "+w.title(c),()->{Page q=page(w.title(c));move(q,"top."+t,c);return q;});
        for(String c:w.list("chats"))if(d.visible(c))p.add((d.matches(t,c)?"✓   ":"○   ")+w.title(c),()->change(()->d.membership(t,c)));
        return p;
    }
    public Page feeds(){
        Page p=page("Ленты");
        p.add("+ Собрать ленту",()->ask("Название","",s->w.create("feeds",s)));
        List<String> feeds=w.list("feeds");feeds.add(0,"feed");
        for(String id:feeds)sub(p,d.path(id),()->feed(id));return p;
    }
    public Page feed(String id){
        Page p=page(d.path(id)).add("Читать",()->ui.open(id,""));toggle(p,"Только непрочитанные","onlyNew."+id);member(p,"Ярлык","short",id);
        if(!id.equals("feed"))edit(p,"Название","title."+id);
        for(String c:w.list("chats"))if(w.get("type."+c).equals("Канал")&&d.visible(c)){
            if(id.equals("feed"))toggle(p,"Скрыть · "+w.title(c),"exclude."+c);
            else member(p,w.title(c),"sources."+id,c);
        }
        return p;
    }
    public Page saved(){
        Page p=page("Избранное");
        p.add("Открыть выборку",()->ui.open("saved",""));
        options(p,"Вид","savedView","Все","Мои заметки","Файлы","Ссылки","Медиа");
        options(p,"Порядок","savedOrder","Вручную","Сохранение","Публикация","Источник");
        sub(p,"Источник · "+d.path(w.get("sourceFilter")),()->{
            Set<String> sources=new LinkedHashSet<>();
            for(String m:w.list("saved"))if(d.accessible(m))sources.add(w.get("origin."+m));
            Page select=page("Источник").add("Все",()->change(()->w.set("sourceFilter","")));
            for(String c:sources)select.add(d.path(c),()->change(()->w.set("sourceFilter",c)));return select;
        });
        toggle(p,"Любая из меток (иначе все)","anyTag");
        p.add("Сбросить фильтры",()->change(()->{for(String k:new String[]{"sourceFilter","savedView","filterTags"})w.set(k,"");}));
        p.add("+ Новая метка",()->ask("Метка","",s->w.create("tags",s)));
        for(String t:w.list("tags")){
            member(p,w.get("icon."+t)+" "+w.title(t),"filterTags",t);
            sub(p,"Изменить · "+w.title(t),()->{
                Page tag=page(w.title(t));edit(tag,"Название","title."+t);edit(tag,"Значок","icon."+t);edit(tag,"Цвет","color."+t);
                member(tag,"Ярлык","short",t);
                for(String other:w.list("tags"))if(!other.equals(t))
                    tag.add("Объединить с "+w.title(other),()->ui.confirm("Объединить метки?",()->{d.mergeTag(t,other);ui.close();}));
                return tag.add("Удалить метку",()->ui.confirm("Записи останутся в избранном",()->{d.mergeTag(t,"");ui.close();}));
            });
        }
        p.add("Экспорт с вложениями · ZIP",()->ui.archive(new SavedExport(w)));
        p.note("Учитываются текущие фильтры. Материалы с запретом копирования пропускаются.");
        p.add("Экспорт выборки · Markdown",()->ui.export("Photon.md",markdown(d.saved())));
        p.add("Экспорт выборки · JSON",()->ui.export("Photon.json",json(d.saved())));
        return p;
    }
    String markdown(List<String> ids){
        StringBuilder text=new StringBuilder();
        for(String m:ids)if(d.accessible(m)&&!w.flag("noCopy."+d.root(w.get("origin."+m))))text.append("## ").append(d.path(w.get("origin."+m))).append(" · ").append(w.time(m,"dd.MM.yyyy HH:mm"))
            .append("\n\n").append(w.title(m)).append("\n\n").append(w.get("note."+m)).append("\n\n");
        return text.toString();
    }
    static String escape(String text){
        StringBuilder out=new StringBuilder("\"");
        for(char c:text.toCharArray()){
            if(c<' ')out.append(String.format(Locale.ROOT,"\\u%04x",(int)c));
            else {if(c=='"'||c=='\\')out.append('\\');out.append(c);}
        }
        return out.append('"').toString();
    }
    String json(List<String> ids){
        List<String> rows=new ArrayList<>();
        for(String m:ids)if(d.accessible(m)&&!w.flag("noCopy."+d.root(w.get("origin."+m)))){
            List<String> tags=new ArrayList<>();
            for(String id:w.list("tags."+m))tags.add(escape(w.title(id)));
            rows.add("{\"id\":"+escape(m)+",\"source\":"+escape(d.path(w.get("origin."+m)))+",\"text\":"+escape(w.title(m))+
                ",\"date\":"+w.number("time."+m)+",\"note\":"+escape(w.get("note."+m))+",\"tags\":["+String.join(",",tags)+"]}");
        }
        return "["+String.join(",\n",rows)+"]";
    }
    public Page selection(List<String> ids){
        Page p=page("Выбрано  "+ids.size());
        List<String> ordered=new ArrayList<>(ids);ordered.removeIf(m->!d.accessible(m));ordered.sort(d.byTime());
        boolean canCopy=true;for(String m:ordered)if(w.flag("noCopy."+d.root(w.get("origin."+m))))canCopy=false;
        if(canCopy)p.add("Копировать",()->{List<String> text=new ArrayList<>();for(String m:ordered)text.add(w.title(m));ui.copy(String.join("\n",text));});
        p.add("В избранное",()->{for(String m:ordered)d.mark(m,true);ui.close();});
        if(canCopy)sub(p,"Переслать",()->list("Куда",w.list("chats"),c->{
            if(!d.writable(c))throw new IllegalArgumentException("Чат недоступен");
            for(String m:ordered)w.forward(m,c);ui.close();
        }));
        for(String t:w.list("tags"))for(boolean add:new boolean[]{true,false})
            p.add((add?"Назначить · ":"Снять · ")+w.title(t),()->{
                for(String m:ordered)if(add){d.mark(m,true);w.add("tags."+m,t);}else w.remove("tags."+m,t);ui.close();
            });
        return p.add("Удалить у меня",()->ui.confirm("Удалить выбранные сообщения из локальной истории?",()->{
            for(String m:ordered)w.delete(m);ui.close();
        }));
    }
    public Page attachments(String c){
        Page p=page("Вложения");
        p.add("Опрос",()->ui.input("Вопрос и варианты с новой строки","",text->{
            String id=Poll.create(w,c,text);ui.open(c,id);
        }));
        sub(p,"Поделиться контактом",()->{
            Page choose=page("Контакты");
            for(String person:w.list("chats"))if(w.get("type."+person).equals("Контакт")&&d.visible(person)&&!w.flag("removed."+person)&&!w.get("handle."+person).isEmpty()){
                String handle=w.get("handle."+person);
                choose.add(handle,()->ui.confirm("Отправить только публичный адрес "+handle+"?",()->{
                    String id=w.append(c,"Я",handle,false);w.set("contact."+id,person);ui.open(c,id);
                }));
            }
            return choose;
        });
        return p;
    }
    public Page message(String m){
        if(!d.accessible(m))return page("Недоступно");
        String c=w.get("origin."+m);
        Page p=page(summary(m));p.add("К оригиналу",()->ui.open(c,m));
        String media=w.get("media."+m);
        if((media.equals("GIF")||media.equals("Стикеры"))&&!w.flag("noCopy."+d.root(c)))for(String file:w.list("files."+m)){
            if(w.list("library."+media).contains(file))sub(p,"В библиотеке · "+w.title(file),()->asset(media,file));
            else p.add("Сохранить в "+media+" · "+w.title(file),()->change(()->new MediaShelf(w,media).keep(m,file)));
        }
        if(!w.list("options."+m).isEmpty()&&w.get("author."+m).equals("Я"))toggle(p,"Закрыть опрос","pollClosed."+m);
        p.add("Копировать ссылку",()->ui.copy("photon://message/"+c+"/"+m));
        if(d.writable(c)){
            p.add("Открыть обсуждение",()->ui.open(d.thread(m),""));
            p.add("Цитировать фрагмент",()->ui.input("Оставьте фрагмент",w.title(m),s->{d.reply(c,m,s);ui.open(c,"");}));
        }
        if(!w.flag("noCopy."+d.root(c)))p.add("Личная копия · останется после удаления оригинала",()->{d.copy(m);ui.close();});
        if(w.list("saved").contains(m)){edit(p,"Моя заметка","note."+m);move(p,"saved",m);}
        if(w.pins(c).contains(m))move(p,"pins."+c,m);
        if(w.flag("edited."+m))sub(p,"История изменений",()->{
            Page h=page("Версии");for(String v:w.list("versions."+m))h.note(w.time(v,"dd.MM HH:mm")+"  "+w.title(v));return h;
        });
        if(!w.reactions(m).isEmpty())sub(p,"Все реакции",()->{
            Page r=page("Реакции");for(String key:w.reactions(m))r.note(Emoji.label(w,key)+" · "+String.join(", ",w.actors(m,key)));return r;
        });
        p.add("Сохранить жалобу локально",()->ask("Причина","",s->w.create("reports."+m,s)));
        return p;
    }
    public Page pins(String c){
        Page p=page("Закреплённые · "+w.pins(c).size());
        toggle(p,"Скрыть строку закреплений","noPins."+c);
        p.add("Поиск по закреплениям",()->ui.search(c,"есть:закреп "));
        for(String m:w.pins(c))p.add(summary(m),()->ui.open(c,m));return p;
    }
    public Page inbox(String filter){
        Page p=page("Входящие");
        for(String k:new String[]{"","answer","mention"})sub(p,k.isEmpty()?"Все":k.equals("answer")?"Ответы":"Упоминания",()->inbox(k));
        for(String m:d.inbox(filter)){
            String c=w.get("origin."+m),ref=w.get("reply."+m);
            String kind=(w.flag("answer."+m)?"Ответ ":"")+(w.flag("mention."+m)?"@ ":"");
            sub(p,(w.flag("seen."+m)?"":"● ")+kind+d.path(c)+" · "+w.list("unread."+c).size()+"\n"+summary(m),()->{
                if(!d.accessible(m))return page("Недоступно");
                Page card=page(d.path(c));
                if(!ref.isEmpty())card.note(d.quote(m));
                card.note(w.get("author."+m)+"\n"+w.title(m));
                card.add("Перейти",()->ui.open(c,m));
                if(d.writable(c))card.add("Ответить здесь",()->ask("Ответ","",text->{
                    if(text.isEmpty())return;
                    String sent=w.append(c,"Я",text,false);w.set("reply."+sent,m);w.set("seen."+m,"1");
                }));
                toggle(card,"Прочитано","seen."+m);toggle(card,"Без уведомлений","quiet."+c);
                sub(card,"Действия",()->message(m));return card;
            });
        }
        if(d.inbox(filter).isEmpty())p.note("Здесь появятся ответы и упоминания");return p;
    }
    public Page queue(String c){
        Page p=page(c.isEmpty()?"Запланировано":"Студия автора");
        if(!c.isEmpty()){
            p.add("+ Черновик",()->ask("Заголовок","",s->ed.draft(c,s,"")));
            toggle(p,"Требовать согласования","approval."+c);
            toggle(p,"Закрыть предложения","noSuggestions."+c);
            sub(p,"Предложенные посты",()->proposals(c));
            p.add("Статистика · CSV",()->ui.export("Photon.csv",ed.csv(c)));
            sub(p,"Журнал",()->journal(c));
        }
        List<String> drafts=w.list(c.isEmpty()?"scheduled":"drafts."+c);
        drafts.sort(Comparator.comparingLong(id->w.number("due."+id)));
        for(String id:drafts)if(d.visible(w.get("dest."+id)))sub(p,w.get("stage."+id)+"   "+w.get("when."+id)+"\n"+w.title(id),()->draft(id));
        return p.note("Локальная очередь. Публикация при открытом приложении в выбранном аккаунте.");
    }
    Page proposals(String c){
        Page p=page("Предложения");
        if(!d.writable(c))return p.note("Нет доступа");
        List<String> all=w.list("suggestions."+c);Collections.reverse(all);
        for(String id:all)sub(p,w.get("status."+id)+" · "+w.time(id,"dd.MM HH:mm")+"\n"+Discussions.excerpt(w.title(id)),()->{
            Page post=page("Предложение").note(w.title(id));
            if(w.get("status."+id).equals("Новое")){
                post.add("Принять в черновики",()->{String fresh=ed.review(c,id,true);ui.refresh();ui.show(()->draft(fresh));});
                post.add("Отклонить",()->change(()->ed.review(c,id,false)));
            }
            String accepted=w.get("proposalDraft."+id);
            if(!accepted.isEmpty())sub(post,"Открыть в студии",()->draft(accepted));
            return post;
        });
        if(all.isEmpty())p.note("Пока нет предложений");return p;
    }
    public Page series(String c,String selected){
        Page p=page(selected.isEmpty()?"Серии публикаций":selected);
        Map<String,List<String>> series=ed.series(c);
        if(series.isEmpty())return p.note("Укажите серию в черновике, чтобы собрать выпуски вместе.");
        if(selected.isEmpty())series.forEach((name,ids)->sub(p,name+" · "+ids.size(),()->series(c,name)));
        else{
            List<String> ids=series.getOrDefault(selected,Collections.emptyList());int index=0;
            for(String m:ids)p.add((++index==1?"Читать сначала":Integer.toString(index))+"   "+w.value("heading."+m,summary(m)),()->ui.open(c,m));
        }
        return p;
    }
    Page journal(String c){
        Page p=page("Журнал");List<String> events=w.list("journal."+c);Collections.reverse(events);
        for(String e:events)p.note(w.time(e,"dd.MM HH:mm")+"  "+w.title(e));return p;
    }
    public Page draft(String id){
        if(!d.visible(w.get("dest."+id)))return page("Нет доступа");
        String stage=w.get("stage."+id),published=w.get("published."+id);
        Page p=page(stage);
        if(!published.isEmpty()){
            if(d.accessible(published)){
                p.add("К публикации",()->ui.open(w.get("dest."+id),published));
                p.add("Исправить",()->ask("Текст",w.title(published),s->ed.correct(id,s)));
                sub(p,"История изменений",()->message(published));
                p.add("Снять",()->ui.confirm("Удалить публикацию из канала?",()->change(()->ed.stage(id,"Снято"))));
            }
            return p;
        }
        if(stage.equals("Черновик")){
            edit(p,"Заголовок","title."+id);edit(p,"Текст","body."+id);
            edit(p,"Серия","series."+id);edit(p,"Подпись","signature."+id);
            p.add("+ Вложения · "+w.list("files."+id).size()+" / 30",()->ui.attachDraft(id));
            for(String file:w.list("files."+id))sub(p,w.title(file),()->{
                Page card=page(w.title(file));move(card,"files."+id,file);
                return card.add("Убрать из публикации",()->change(()->ed.detach(id,file)));
            });
            edit(p,"Описание медиа","alt."+id);
            p.add("На согласование",()->change(()->ed.stage(id,"На согласовании")));
        }else{
            p.note(w.title(id)+"\n"+w.get("body."+id));
            p.add("Вернуть в черновики",()->change(()->ed.stage(id,"Черновик")));
        }
        edit(p,"Заметки редакции","private."+id);
        if(stage.equals("На согласовании"))p.add("Одобрить",()->change(()->ed.stage(id,"Одобрено")));
        for(String device:new String[]{"Телефон","ПК"})p.add("Предпросмотр · "+device,()->ui.previewDraft(id,device.equals("Телефон")));
        if(stage.equals("Черновик")||stage.equals("Одобрено")){
            toggle(p,"Без звука","silent."+id);
            edit(p,"Время (гггг-мм-дд чч:мм)","when."+id);edit(p,"Часовой пояс","zone."+id);
            p.add("Запланировать",()->change(()->ed.stage(id,"В расписании")));
            p.add("Опубликовать",()->change(()->ed.publish(id)));
        }
        return p;
    }
    public Page chat(String c){
        if(!d.visible(c))return page("Недоступно");
        Page p=page(d.path(c));String type=w.get("type."+c);
        if(c.equals("saved"))return saved();
        if(d.feed(c))return feed(c);
        member(p,"Ярлык","short",c);toggle(p,"Важное","important."+c);
        options(p,"Оформление","layout."+c,"По умолчанию","Лента","Пузыри");
        sub(p,"Закрепления",()->pins(c));sub(p,"Обсуждения и темы",()->topics(c));
        if(type.equals("Контакт"))sub(p,"Контакт",()->contact(c));
        else if(d.parent(c).isEmpty())sub(p,"Управление",()->community(c));
        else sub(p,"Свойства обсуждения",()->thread(c));
        if(type.equals("Канал")){
            sub(p,"Студия автора",()->queue(c));toggle(p,"Чистое чтение","reading."+c);
            sub(p,"Серии публикаций",()->series(c,""));
            if(!w.flag("noSuggestions."+c))p.add("Предложить пост",()->ask("Текст предложения","",s->ed.suggest(c,s)));
        }
        if(d.writable(c)){
            p.add("Отложить текущий текст",()->{
                String body=w.get("draft."+c);
                if(body.trim().isEmpty())throw new IllegalArgumentException("Сначала введите сообщение");
                String id=ed.draft(c,"",body);
                for(String k:new String[]{"reply.","quote."}){w.set(k+id,w.get(k+c));w.set(k+c,"");}
                w.set("draft."+c,"");ui.show(()->draft(id));
            });
            toggle(p,"Беззвучная отправка","silent."+c);
        }
        sub(p,"Очередь сообщений",()->queue(""));
        p.add("Экспорт переписки · Markdown",()->ui.export("Chat.md",markdown(w.list("history."+c))));
        return p;
    }
    public Page topics(String c){
        Page p=page("Обсуждения");
        if(d.writable(c))p.add("+ Создать тему",()->ask("Заголовок","",s->d.topic(c,s,"Тема")));
        options(p,"Порядок","topicOrder."+c,"Новые","Активность","Название");
        toggle(p,"Показать архив","showArchived."+c);
        edit(p,"Поиск по названию и меткам","topicSearch."+c);
        List<String> topics=w.list("topics."+c);Collections.reverse(topics);
        switch(w.get("topicOrder."+c)){
            case "Активность" -> topics.sort(Comparator.comparingLong(t->-w.number("time."+w.last(t))));
            case "Название" -> topics.sort(Comparator.comparing(w::title));
        }
        for(String t:topics)if(d.visible(t)&&w.flag("archived."+t)==w.flag("showArchived."+c)&&
            Search.norm(w.title(t)+" "+w.get("labels."+t)).contains(Search.norm(w.get("topicSearch."+c))))
            p.add(w.title(t)+"  ·  "+w.get("state."+t)+"   "+w.get("labels."+t)+"\n"+w.list("history."+t).size()+" репл.  ·  "+w.time(w.last(t),"dd.MM HH:mm"),()->ui.open(t,""));
        return p;
    }
    public Page thread(String t){
        Page p=page(w.title(t));edit(p,"Заголовок","title."+t);edit(p,"Описание","bio."+t);edit(p,"Метки","labels."+t);
        options(p,"Сортировка","discussionOrder."+t,"По времени","Новые","Популярные");
        toggle(p,"Подписка","sub."+t);toggle(p,"Архив","archived."+t);
        for(String state:new String[]{"Открыто","Решено","Закрыто"})p.add((w.get("state."+t).equals(state)?"✓ ":"")+state,()->change(()->{
            w.set("state."+t,state);w.set("locked."+t,state.equals("Закрыто")?"1":"");
        }));
        Set<String> authors=new LinkedHashSet<>();for(String m:w.list("history."+t))authors.add(w.get("author."+m));
        return p.note("Участники   "+String.join(", ",authors));
    }
    public Page community(String c){
        Page p=page(w.title(c));
        if(w.list("servers").contains(c)){
            edit(p,"Мой ник здесь","nickname."+c);edit(p,"О себе на сервере","serverBio."+c);
            p.add("Мой аватар здесь",()->ui.picture("avatar."+c));
            p.add("+ Категория",()->ask("Категория","",name->w.create("categories."+c,name)));
            for(String cat:w.list("categories."+c))sub(p,w.title(cat),()->{
                Page x=page(w.title(cat));edit(x,"Название","title."+cat);move(x,"categories."+c,cat);return x;
            });
            for(String room:w.list("rooms."+c))sub(p,"# "+w.title(room),()->room(c,room));
        }
        p.add("Аватар сообщества",()->ui.picture("avatar."+c));
        edit(p,"Адрес","handle."+c);edit(p,"Описание","bio."+c);edit(p,"Приветствие","welcome."+c);edit(p,"Правила","rules."+c);
        options(p,"Доступ","access."+c,"Закрытый","По заявкам","Публичный");
        options(p,"История","historyMode."+c,"Для всех","После вступления");
        options(p,"Реакции","reactionPolicy."+c,"Все","Unicode","Быстрые","Отключены");
        toggle(p,"Запретить пересылку и копии","noCopy."+c);
        sub(p,"Участники и роли",()->members(c));
        sub(p,"Встречи",()->events(c));sub(p,"Журнал",()->journal(c));
        sub(p,"Связанные ресурсы",()->{
            Page links=page("Ресурсы");for(String x:w.list("chats"))if(!x.equals(c)&&!w.get("type."+x).equals("Контакт")&&d.visible(x))member(links,w.title(x),"links."+c,x);
            return links;
        });
        return p;
    }
    Page room(String s,String c){
        Page p=page(w.title(c));edit(p,"Название","title."+c);edit(p,"Тема","bio."+c);
        options(p,"Тип","type."+c,"Текстовая","Голосовая","Объявления","Форум","Конференция");
        toggle(p,"Скрыть у меня","hidden."+c);toggle(p,"Любимая","important."+c);
        toggle(p,"Без счётчика","noCount."+c);member(p,"Ярлык","short",c);move(p,"rooms."+s,c);
        List<String> categories=w.list("categories."+s);categories.add(0,"");
        for(String cat:categories)p.add((cat.equals(w.get("category."+c))?"✓  ":"")+(cat.isEmpty()?"Без категории":w.title(cat)),()->change(()->w.set("category."+c,cat)));
        return p;
    }
    Page members(String c){
        Page p=page("Участники");edit(p,"Поиск","memberSearch."+c);
        p.add("+ Роль",()->ask("Роль","",name->{w.create("roles."+c,name);ed.log(c,"Добавлена роль "+name);}));
        for(String r:w.list("roles."+c))sub(p,w.title(r),()->{
            Page role=page(w.title(r));edit(role,"Название","title."+r);edit(role,"Цвет","color."+r);move(role,"roles."+c,r);
            for(Policy.Right right:Policy.Right.values())options(role,right.label,"right."+r+"."+right,"Унаследовано","Разрешено","Запрещено");
            return role;
        });
        Set<String> authors=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<String> rooms=w.list("rooms."+c);rooms.add(c);
        for(String room:rooms)for(String m:w.list("history."+room))authors.add(w.get("author."+m));
        for(String name:authors)if(Search.norm(name).contains(Search.norm(w.get("memberSearch."+c))))sub(p,name,()->{
            Page user=page(name);for(String r:w.list("roles."+c))member(user,w.title(r),"assigned."+c+"."+name,r);
            for(Policy.Right right:Policy.Right.values()){
                List<Policy.Rule> rules=new ArrayList<>();
                for(String r:w.list("assigned."+c+"."+name))rules.add(Policy.rule(w.get("right."+r+"."+right)));
                user.note(right.label+" · "+(Policy.allowed(right.basic,rules)?"Разрешено":"Запрещено"));
            }
            return user;
        });
        return p;
    }
    Page events(String c){
        Page p=page("Встречи");
        p.add("+ Создать встречу",()->ask("Название","",s->{String id=w.create("events."+c,s);w.set("zone."+id,ZoneId.systemDefault().getId());}));
        for(String id:w.list("events."+c))sub(p,w.title(id)+"  "+w.get("when."+id),()->{
            Page e=page(w.title(id));edit(e,"Время (гггг-мм-дд чч:мм)","when."+id);edit(e,"Часовой пояс","zone."+id);
            edit(e,"Ведущие","hosts."+id);edit(e,"Место или комната","place."+id);
            options(e,"Участие","rsvp."+id,"Не выбрано","Буду","Интересно","Не приду");
            return e.add("Экспорт .ics · 1 час",()->{
                Instant time=Instant.ofEpochMilli(Editorial.instant(w.get("when."+id),w.get("zone."+id)));
                var fmt=java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
                ui.export("Event.ics","BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Astronika//Photon//RU\r\nBEGIN:VEVENT\r\nUID:"+id+"@photon\r\nDTSTAMP:"+fmt.format(Instant.now())+"\r\nDTSTART:"+fmt.format(time)+"\r\nDURATION:PT1H\r\nSUMMARY:"+w.title(id).replaceAll("[\\r\\n]"," ")+"\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n");
            });
        });return p;
    }
}
