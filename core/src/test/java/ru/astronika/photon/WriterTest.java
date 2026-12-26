package ru.astronika.photon;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WriterTest {
    private final Queue<Runnable> jobs=new ArrayDeque<>();
    private final List<Exception> errors=new ArrayList<>();
    private final List<byte[]> writes=new ArrayList<>();
    private boolean fail;
    private final WorkspaceWriter writer=new WorkspaceWriter(jobs::add,new Workspace.Store() {
        public byte[] read(){return null;}
        public void write(byte[] state) throws Exception {
            if(fail) throw new java.io.IOException("storage unavailable");
            writes.add(state);
        }
    },errors::add);

    @Test void pendingChangesAreCoalescedAndIsolated() throws Exception {
        Workspace model=new Workspace(null);
        for(int i=0;i<100;i++){model.set("draft","text"+i);writer.request(model);}
        assertEquals(1,jobs.size());
        model.set("draft","later");
        jobs.remove().run();
        assertEquals(1,writes.size());
        assertEquals("text99",new Workspace(writes.get(0)).get("draft"));
        writer.request(model);
        jobs.remove().run();
        writer.request(model);
        assertTrue(jobs.isEmpty());
        assertEquals("later",new Workspace(writes.get(1)).get("draft"));
    }
    @Test void failedSnapshotCanBeRequestedAgain() throws Exception {
        Workspace model=new Workspace(null);
        fail=true;
        writer.request(model);
        jobs.remove().run();
        assertEquals(1,errors.size());
        fail=false;
        writer.request(model);
        jobs.remove().run();
        assertEquals(1,writes.size());
    }
}
