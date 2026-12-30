package ru.astronika.photon.ui.navigation;

import ru.astronika.photon.Markup;
import ru.astronika.photon.Workspace;
import java.util.ArrayList;
import java.util.List;

/** Shared navigation projection: neither toolkit owns folder or unread-count semantics. */
public final class NavigationData {
    public enum Kind { CHAT, FOLDER, ARCHIVE, SAVED, FEEDS, CATEGORY, TEXT_ROOM, VOICE_ROOM }
    public record Entry(Kind kind, String id) {}
    public record ChatRow(String title, String preview, String time, int unread, boolean mention,
                          boolean muted, boolean pinned, boolean draft) {}
    private NavigationData() {}

    public static List<Entry> chats(Workspace w, String tab, boolean archive, String query) {
        List<Entry> rows = new ArrayList<>();
        List<String> chats = w.chats(tab, archive, query);
        List<String> pinned = w.list("top."+tab);
        boolean system = !archive && query.isBlank() && tab.isEmpty();
        if(system && !"Снизу".equals(w.get("archivePosition")))rows.add(new Entry(Kind.ARCHIVE,"archive"));
        if(system)rows.add(new Entry(Kind.SAVED,"saved"));
        for (String id : chats)
            if (archive || !query.isBlank() || w.get("folder."+id).isEmpty() || pinned.contains(id)) rows.add(new Entry(Kind.CHAT,id));
        if(!archive && query.isBlank())for (String folder : w.list("folders")) {
            if(!tab.isEmpty() && chats.stream().noneMatch(id->folder.equals(w.get("folder."+id))&&!pinned.contains(id)))continue;
            rows.add(new Entry(Kind.FOLDER,folder));
            if (!w.flag("closed."+folder))
                for (String id : chats)
                    if (folder.equals(w.get("folder."+id)) && !pinned.contains(id)) rows.add(new Entry(Kind.CHAT,id));
        }
        if(system)rows.add(new Entry(Kind.FEEDS,"feed"));
        if(system && "Снизу".equals(w.get("archivePosition")))rows.add(new Entry(Kind.ARCHIVE,"archive"));
        return rows;
    }
    /** A folder is a navigable view; search and archive remain independent. */
    public static List<Entry> folderView(Workspace w,String tab,boolean archive,String query,String folder) {
        if(archive||!query.isBlank())return chats(w,tab,archive,query);
        if(w.list("folders").contains(folder))
            return w.chats(tab,false,"").stream().filter(id->folder.equals(w.get("folder."+id))).map(id->new Entry(Kind.CHAT,id)).toList();
        return chats(w,tab,false,"").stream().filter(e->e.kind()!=Kind.CHAT||w.get("folder."+e.id()).isEmpty()||w.list("top."+tab).contains(e.id())).toList();
    }
    public static boolean moveToFolder(Workspace w,String chat,String folder) {
        if(!w.list("chats").contains(chat)||(!folder.isEmpty()&&!w.list("folders").contains(folder)))return false;
        w.set("folder."+chat,folder);return true;
    }
    public static List<Entry> rooms(Workspace w, String server) {
        List<Entry> rows = new ArrayList<>();
        List<String> categories=w.list("categories."+server);
        categories.add(0,"");
        List<String> ids=w.list("rooms."+server);
        ids.sort(java.util.Comparator.comparing(id->!w.flag("important."+id)));
        for(String category:categories) {
            if(!category.isEmpty()){
                rows.add(new Entry(Kind.CATEGORY,category));
                if(w.flag("closed."+category))continue;
            }
            for(String id:ids) {
                if(!category.equals(w.get("category."+id)) || w.flag("hidden."+id) || !w.d.visible(id))continue;
                rows.add(new Entry("Голосовая".equals(w.get("type."+id))?Kind.VOICE_ROOM:Kind.TEXT_ROOM,id));
            }
        }
        return rows;
    }
    public static ChatRow row(Workspace w, String id, String tab) {
        String last=w.last(id), draft=w.get("draft."+id);
        String preview=draft.isEmpty()?Markup.preview(w,w.title(last)):"Черновик: "+draft;
        if(draft.isEmpty() && preview.isBlank() && !last.isEmpty()){
            if(!w.get("audio."+last).isEmpty())preview="Голосовое сообщение";
            else if(!w.get("video."+last).isEmpty())preview="Кружок";
            else if(!w.list("files."+last).isEmpty())preview=w.title(w.list("files."+last).get(0));
        }
        long time=w.number("time."+last);
        String timestamp="";
        if(time>0) {
            var date=java.time.Instant.ofEpochMilli(time).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            var today=java.time.LocalDate.now();
            timestamp=date.equals(today)?w.time(last,"HH:mm"):date.equals(today.minusDays(1))?"Вчера":w.time(last,"dd.MM");
        }
        return new ChatRow(w.title(id),preview,timestamp,w.list("unread."+id).size(),
                !w.get("mentions."+id).isEmpty(),w.flag("quiet."+id),w.list("top."+tab).contains(id),!draft.isEmpty());
    }
}
