package ru.astronika.photon;

import java.util.Arrays;

public final class IconSheet {
    public static final int SIZE = 48;
    private static final String[] KEYS = "archive arrow_left bookmark chevron_down chevron_right ellipsis folder folder_open grip_vertical hash layers list_filter menu messages_square mic mic_off panel_left paperclip pencil phone phone_off plus search send server settings user_round users video volume_2 x smile reply forward pin trash copy bell play circle_check".split(" ");
    public static int offset(String key) {
        int index = Arrays.asList(KEYS).indexOf(key);
        if (index < 0) throw new IllegalArgumentException(key);
        return SIZE * index;
    }
}
