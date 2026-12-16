package uk.glimpse.viewer;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * The parent's set together with the access Android grants for it. Pages are served on WebView threads while picks and
 * saves run elsewhere, so every method is thread-safe.
 */
final class MediaLibrary {
    interface Grants {
        Set<String> persisted();

        /** Returns false when Android refuses a persistable grant. */
        boolean take(String uri);

        void release(String uri);
    }

    static final class Description {
        final String name, mime;

        Description(String name,String mime) {
            this.name=name;
            this.mime=mime;
        }
    }

    static final class Snapshot {
        final List<SavedSet.Entry> entries;
        final int position, visitOnly, generation, lost;

        private Snapshot(List<SavedSet.Entry> entries,int position,int visitOnly,int generation,int lost) {
            this.entries=entries;
            this.position=position;
            this.visitOnly=visitOnly;
            this.generation=generation;
            this.lost=lost;
        }
    }

    /** The page asked for an item from an earlier set, or for one the set no longer has. */
    static final class StaleReference extends IOException {
        StaleReference() {
            super("The item is not in the current set");
        }
    }

    private static final Logger LOGGER=Logger.getLogger("Glimpse");
    private static final String UNREADABLE_SUFFIX=".unreadable";

    private final File file, unreadableCopy;
    private final Grants grants;
    private final Executor writer;
    // Taken before this library's monitor, never while holding it, so file writes land in snapshot order.
    private final Object fileLock=new Object();
    private final AtomicBoolean positionSavePending=new AtomicBoolean();
    // Guarded by this library's monitor.
    private SavedSet set;
    private final List<String> pendingShare=new ArrayList<>();
    private List<String> lastBatch=Collections.emptyList();
    private int generation, lostSinceLastVisit;

    MediaLibrary(File file,Grants grants,Executor writer) {
        this.file=file;
        this.unreadableCopy=new File(file.getParentFile(),file.getName()+UNREADABLE_SUFFIX);
        this.grants=grants;
        this.writer=writer;
    }

    /** Loads the set and matches it with Android's grants. Call once at launch, before anything else. */
    void open() {
        synchronized(fileLock) {
            SavedSet loaded=SavedSet.load(file);
            synchronized(this) { set=loaded; }
            if(loaded.status()==SavedSet.Status.UNREADABLE) {
                setAsideUnreadableFile();
                return;
            }
            reconcile();
        }
    }

    private void setAsideUnreadableFile() {
        try {
            Files.move(file.toPath(),unreadableCopy.toPath(),StandardCopyOption.REPLACE_EXISTING);
            LOGGER.warning("The saved set could not be read, so it was set aside and every grant is kept");
        } catch(IOException failure) {
            LOGGER.warning("Could not set the unreadable saved set aside: "+failure.getClass().getSimpleName());
        }
    }

    /** Android may drop old grants once its cap is reached, and an interrupted clear can leave grants behind. */
    private void reconcile() {
        Set<String> granted=grants.persisted();
        List<String> orphans=new ArrayList<>();
        int lost;
        synchronized(this) {
            LOGGER.info("Persisted grants: "+granted.size()+", saved items: "+set.size());
            // Losing every grant at once is far likelier to be a platform quirk, such as a device transfer, than revocation.
            if(granted.isEmpty() && set.size()>0) return;
            lost=set.reconcile(granted);
            lostSinceLastVisit=lost;
            Set<String> inSet=new HashSet<>();
            for(SavedSet.Entry entry : set.entries()) inSet.add(entry.uri);
            for(String uri : granted) if(!inSet.contains(uri)) orphans.add(uri);
        }
        if(lost>0) {
            LOGGER.warning(lost+" saved items lost their access since the last visit");
            saveOrLog();
        }
        if(unreadableCopy.exists()) {
            if(!orphans.isEmpty()) LOGGER.info(orphans.size()+" grants are kept for the unreadable saved set");
            return;
        }
        for(String uri : orphans) grants.release(uri);
    }

    synchronized void holdShare(List<String> uris) {
        pendingShare.clear();
        pendingShare.addAll(uris);
    }

    synchronized List<String> takeShare() {
        List<String> taken=new ArrayList<>(pendingShare);
        pendingShare.clear();
        return taken;
    }

    synchronized int pendingShareCount() {
        return pendingShare.size();
    }

    synchronized void dropShare() {
        pendingShare.clear();
    }

    /** Shared items cannot keep their access after the app closes, so they stay for this visit only. */
    int addShared(List<String> uris,List<Description> descriptions) {
        List<SavedSet.Entry> media=new ArrayList<>();
        for(int index=0;index<uris.size();index++) {
            Description description=descriptions.get(index);
            if(description!=null) media.add(new SavedSet.Entry(uris.get(index),description.name,description.mime,false));
        }
        return addBatch(media);
    }

    /** Returns how many items were remembered. Past the grant limit Android silently evicts the oldest grants. */
    int addPicked(List<String> uris,List<Description> descriptions,int grantLimit) {
        Set<String> persisted=grants.persisted();
        int available=grantLimit-persisted.size(), taken=0, refused=0, remembered=0;
        List<SavedSet.Entry> media=new ArrayList<>();
        for(int index=0;index<uris.size();index++) {
            String uri=uris.get(index);
            Description description=descriptions.get(index);
            boolean alreadyGranted=persisted.contains(uri), granted=alreadyGranted;
            if(!alreadyGranted && taken<available) {
                granted=grants.take(uri);
                if(granted) taken++;
                else refused++;
            }
            if(description==null) {
                if(granted && !alreadyGranted) {
                    grants.release(uri);
                    taken--;
                }
                continue;
            }
            if(granted) remembered++;
            media.add(new SavedSet.Entry(uri,description.name,description.mime,granted));
        }
        if(refused>0) LOGGER.warning(refused+" picked items cannot be remembered, keeping them for this visit");
        addBatch(media);
        saveOrLog();
        return remembered;
    }

    private synchronized int addBatch(List<SavedSet.Entry> batch) {
        List<String> added=new ArrayList<>();
        for(SavedSet.Entry entry : batch)
            if(set.add(entry.uri,entry.name,entry.mime,entry.remembered)==1) added.add(entry.uri);
        lastBatch=added;
        return added.size();
    }

    /** Reading the snapshot reports items lost since the last visit only once. */
    synchronized Snapshot snapshot() {
        Snapshot snapshot=new Snapshot(set.entries(),set.position(),set.visitOnlyCount(),generation,lostSinceLastVisit);
        lostSinceLastVisit=0;
        return snapshot;
    }

    /** Positions are reused by the next set, so a request must name the generation it was made for. */
    synchronized String uriAt(int index,int generation) throws StaleReference {
        if(generation!=this.generation || index<0 || index>=set.size()) throw new StaleReference();
        return set.get(index).uri;
    }

    void rememberPosition(int index) {
        synchronized(this) { set.position(index); }
        if(!positionSavePending.compareAndSet(false,true)) return;
        try {
            writer.execute(()->{
                positionSavePending.set(false);
                saveOrLog();
            });
        } catch(RejectedExecutionException writerStopped) {
            positionSavePending.set(false);
            saveOrLog();
        }
    }

    /** Releases every persisted grant, not only the set's, because the app persists grants for nothing else. */
    void clear() {
        synchronized(this) {
            set.clear();
            generation++;
            lastBatch=Collections.emptyList();
        }
        try {
            save();
        } catch(IOException failure) {
            // The old set is still on disk, so its grants stay and it keeps working after a relaunch.
            throw new UncheckedIOException(failure);
        }
        // Grants go last: if the app dies part-way, the next launch finds an empty set and releases the orphans.
        if(unreadableCopy.exists() && !unreadableCopy.delete()) LOGGER.warning("Could not delete the unreadable saved set");
        for(String uri : grants.persisted()) grants.release(uri);
    }

    void discardLastBatch() {
        List<String> released;
        synchronized(this) {
            released=set.remove(lastBatch);
            generation++;
            lastBatch=Collections.emptyList();
        }
        saveOrLog();
        for(String uri : released) grants.release(uri);
    }

    void flush() {
        saveOrLog();
    }

    /** Every write comes through here. Snapshotting inside the file lock stops an older snapshot from landing last. */
    private void save() throws IOException {
        synchronized(fileLock) {
            List<String> lines;
            synchronized(this) { lines=set.serialise(); }
            SavedSet.write(file,lines);
        }
    }

    private void saveOrLog() {
        try {
            save();
        } catch(IOException failure) {
            LOGGER.warning("Could not save the set: "+failure.getClass().getSimpleName());
        }
    }
}
