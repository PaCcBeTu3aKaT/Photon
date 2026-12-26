package ru.astronika.photon;

import java.util.*;

public final class Policy {
    public enum Right {
        READ("Чтение",true),WRITE("Отправка",true),ATTACH("Вложения",true),REACT("Реакции",true),
        THREAD("Ветки",true),TOPIC("Темы",false),INVITE("Приглашения",false),PIN("Закрепления",false),
        CALL("Звонки",true),MODERATE("Модерация",false),ROLES("Роли",false),PUBLISH("Публикации",false),
        REVIEW("Согласование",false),ANALYTICS("Статистика",false);
        public final String label;public final boolean basic;
        Right(String label,boolean basic){this.label=label;this.basic=basic;}
    }
    public enum Rule { INHERIT,ALLOW,DENY }
    public static Rule rule(String setting){
        return switch(setting){case "Разрешено"->Rule.ALLOW;case "Запрещено"->Rule.DENY;default->Rule.INHERIT;};
    }
    // A denial at any applicable scope wins. No implicit administrator bypass.
    public static boolean allowed(boolean basic,Collection<Rule> rules){
        return !rules.contains(Rule.DENY)&&(basic||rules.contains(Rule.ALLOW));
    }
}
