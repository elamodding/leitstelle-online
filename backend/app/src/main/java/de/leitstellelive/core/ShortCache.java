package de.leitstellelive.core;

import java.util.function.Supplier;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Hält einen Wert aus der Datenbank wenige Sekunden im Speicher. */
public final class ShortCache<T> {

    private static final long CACHE_MILLIS = 5_000;

    private record Entry<T>(T value, long loadedAt) {
    }

    private final Supplier<T> loader;
    private Entry<T> entry;
    private long generation;

    public ShortCache(Supplier<T> loader) {
        this.loader = loader;
    }

    public T get() {
        long started;
        synchronized (this) {
            if (entry != null && System.currentTimeMillis() - entry.loadedAt <= CACHE_MILLIS) {
                return entry.value;
            }
            started = generation;
        }
        T value = loader.get();
        synchronized (this) {
            // Wurde der Speicher während des Ladens verworfen, kann der Wert schon veraltet sein.
            if (started == generation) {
                entry = new Entry<>(value, System.currentTimeMillis());
            }
        }
        return value;
    }

    /** Verwirft den Wert, in einer Transaktion zusätzlich nach deren Ende. */
    public void forget() {
        clear();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    clear();
                }
            });
        }
    }

    private synchronized void clear() {
        entry = null;
        generation++;
    }
}
