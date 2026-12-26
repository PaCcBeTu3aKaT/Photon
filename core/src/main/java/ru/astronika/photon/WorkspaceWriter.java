package ru.astronika.photon;

import java.util.Properties;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Saves immutable point-in-time copies on a serial worker. One pending copy is
 * enough: each storage transaction replaces the complete account snapshot.
 * Call request on the model owner thread. The executor belongs to the caller.
 */
public final class WorkspaceWriter {
    private final Executor worker;
    private final Workspace.Store store;
    private final Consumer<Exception> onFailure;
    private Properties last;
    private Properties pending;
    private boolean running;

    public WorkspaceWriter(Executor worker, Workspace.Store store, Consumer<Exception> onFailure) {
        this.worker = worker;
        this.store = store;
        this.onFailure = onFailure;
    }

    public synchronized void request(Workspace workspace) {
        Properties next = workspace.copyState();
        if (next.equals(last)) return;
        last = pending = next;
        if (running) return;
        running = true;
        try {
            worker.execute(this::drain);
        } catch (RuntimeException ex) {
            running = false;
            last = null;
            throw ex;
        }
    }

    private void drain() {
        for (;;) {
            Properties state;
            synchronized (this) {
                state = pending;
                pending = null;
                if (state == null) {
                    running = false;
                    return;
                }
            }
            try {
                store.write(Workspace.encode(state));
            } catch (Exception ex) {
                synchronized (this) {
                    if (last == state) last = null;
                }
                try { onFailure.accept(ex); }
                catch (RuntimeException callbackError) { callbackError.printStackTrace(); }
            }
        }
    }
}
