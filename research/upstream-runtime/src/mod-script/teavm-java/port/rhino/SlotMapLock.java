package port.rhino;

/** Monitor-backed shared reads and exclusive writes for Rhino's internal slot map. */
public final class SlotMapLock {
    private long stamp = 2;
    private int readers;

    public synchronized long readLock() {
        await(false);
        readers++;
        return stamp;
    }

    public synchronized long writeLock() {
        await(true);
        return ++stamp;
    }

    private void await(boolean requireNoReaders) {
        boolean interrupted = false;
        while (isWriteLocked() || (requireNoReaders && readers != 0)) {
            try {
                wait();
            } catch (InterruptedException ignored) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }

    public synchronized void unlockRead(long held) {
        if (held != stamp || readers == 0) throw new IllegalMonitorStateException();
        if (--readers == 0) notifyAll();
    }

    public synchronized void unlockWrite(long held) {
        if (held != stamp || !isWriteLocked()) throw new IllegalMonitorStateException();
        if (++stamp == 0) stamp = 2;
        notifyAll();
    }

    public synchronized boolean isReadLocked() {
        return readers != 0;
    }

    public synchronized boolean isWriteLocked() {
        return (stamp & 1L) != 0;
    }
}
