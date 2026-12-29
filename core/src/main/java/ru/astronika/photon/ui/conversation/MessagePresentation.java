package ru.astronika.photon.ui.conversation;

import ru.astronika.photon.Workspace;

/** Shared grouping and layout; presentation never changes the stored message. */
public final class MessagePresentation {
    public record Row(boolean own, boolean flat, boolean newDay, boolean groupStart, String date) {}
    private MessagePresentation(){}
    public static boolean flat(Workspace w,String chat) {
        return switch(w.get("layout."+chat)){
            case "Лента" -> true;
            case "Пузыри" -> false;
            default -> w.flag("flat") || !w.d.server(chat).isEmpty() || w.d.feed(chat) || "Канал".equals(w.get("type."+chat));
        };
    }
    public static Row row(Workspace w,String chat,String id,String previous) {
        boolean day=previous.isEmpty() || !w.time(id,"dd.MM.yyyy").equals(w.time(previous,"dd.MM.yyyy"));
        boolean group=day||!w.get("author."+previous).equals(w.get("author."+id))
            ||!w.get("origin."+previous).equals(w.get("origin."+id))
            ||Math.abs(w.number("time."+id)-w.number("time."+previous))>300_000;
        return new Row("Я".equals(w.get("author."+id)),flat(w,chat),day,group,w.time(id,"dd.MM.yyyy"));
    }
}
