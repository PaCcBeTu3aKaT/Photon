package ru.astronika.photon.ui.navigation;

/** Transport status is not inferred from the presence of a local cache. */
public enum ConnectionState {
    LOCAL(""), ONLINE(""), SEARCHING("Поиск сети…"), CONNECTING("Соединение…"), SYNCING("Обновление…"), ERROR("Нет соединения");
    private final String label;
    ConnectionState(String label){this.label=label;}
    public String title(String section){return label.isEmpty()?section:label;}
}
