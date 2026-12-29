package ru.astronika.photon.ui.navigation;

import ru.astronika.photon.Markup;
import ru.astronika.photon.Workspace;
import java.util.ArrayList;
import java.util.List;

/** Shared navigation projection: neither toolkit owns folder or unread-count semantics. */
public final class NavigationData {
    public enum Kind { CHAT, FOLDER, CATEGORY, TEXT_ROOM, VOICE_ROOM }
    public record Entry(Kind kind, String id) {}
    public record ChatRow(String title, String preview, String time, int unread, boolean mention,
                          boolean muted, boolean pinned, boolean draft) {}
    private NavigationData() {}

    public static List<Entry> chats(Workspace w, String tab, boolean archive, String query) {
        List<Entry> rows = new ArrayList<>();
        List<String> chats = w.chats(tab, archive, query);
        List<String> pinned = w.list("top."+tab);
        for (String id : chats)
            if (w.get("folder."+id).isEmpty() || pinned.contains(id)) rows.add(new Entry(Kind.CHAT,id));
        for (String folder : w.list("folders")) {
            rows.add(new Entry(Kind.FOLDER,folder));
            if (!w.flag("closed."+folder) || !query.isEmpty())
                for (String id : chats)
                    if (folder.equals(w.get("folder."+id)) && !pinned.contains(id)) rows.add(new Entry(Kind.CHAT,id));
        }
        return rows;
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
