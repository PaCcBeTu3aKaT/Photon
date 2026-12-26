package ru.astronika.photon;

import java.nio.file.*;
import java.util.*;
import java.io.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ProfileStoreTest {
    static final class Memory implements Workspace.Store {
        byte[] data;
        boolean fail;
        public byte[] read(){return data;}
        public void write(byte[] raw)throws IOException{if(fail)throw new IOException();data=raw;}
    }
    @Test void migrateOnlyAfterSuccessAndKeepProfileDataApart()throws Exception{
        var index=new Memory();var profiles=Map.of("g",new Memory(),"m",new Memory());
        Workspace w=new Workspace(null);
        w.set("draft","private-g");w.switchTo("m");w.set("draft","private-m");
        index.data=w.snapshot();byte[] before=index.data;
        var store=new ProfileStore(index,profiles::get);
        profiles.get("g").fail=true;
        assertThrows(IOException.class,()->store.write(store.read()));
        assertArrayEquals(before,index.read());
        profiles.get("g").fail=false;store.write(store.read());
        assertFalse(new String(index.data).contains("private-"));
        assertFalse(new String(profiles.get("m").data).contains("private-g"));
        assertFalse(new String(profiles.get("g").data).contains("private-m"));
        var loaded=new Workspace(store.read());
        assertEquals("private-m",loaded.get("draft"));loaded.switchTo("g");assertEquals("private-g",loaded.get("draft"));
        profiles.get("m").data=profiles.get("g").data;
        assertThrows(IOException.class,store::read);
    }
    @Test void mediaMigrationIsIdempotent(@TempDir Path temp)throws Exception{
        Workspace w=new Workspace(null);
        w.set("audio."+w.last(w.get("current")),"voice-42.wav");
        Files.writeString(temp.resolve("voice-42.wav"),"audio");
        ProfileStore.migrateMedia(w,temp.toFile());ProfileStore.migrateMedia(w,temp.toFile());
        assertEquals("audio",Files.readString(temp.resolve("media-g/voice-42.wav")));
        assertFalse(Files.exists(temp.resolve("media-m/voice-42.wav")));
        assertThrows(IOException.class,()->ProfileStore.directory(temp.toFile(),"../other"));
    }
}
