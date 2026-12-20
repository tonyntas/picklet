package uk.picklet.viewer;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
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

    private static final Logger LOGGER=Logger.getLogger("Picklet");
    private static final String UNREADABLE_SUFFIX=".unreadable";

    private final File file, unreadableCopy;
    private final Grants grants;
    private final Executor writer;
    // Taken before this library's monitor, never while holding it, so file writes land in snapshot order. Entries and
    // the last batch change only while it is held, so a removal worked out on a copy still matches when applied.
    private final Object fileLock=new Object();
    // Guarded by fileLock.
    private boolean savingStopped;
    private final AtomicBoolean positionSavePending=new AtomicBoolean();
    // Guarded by this library's monitor.
    private SavedSet set;
    private final List<String> pendingShare=new ArrayList<>();
    private List<String> lastBatch=Collections.emptyList();
    private Set<String> lastBatchGrants=Collections.emptySet();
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
            // Saving now would overwrite the only copy, and the next launch would then release every grant as an orphan.
            savingStopped=true;
            LOGGER.warning("Could not set the unreadable saved set aside, so nothing is saved this visit: "+
                    failure.getClass().getSimpleName());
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
        synchronized(fileLock) {
            return addBatch(media,Collections.<String>emptySet());
        }
    }

    /**
     * Returns how many items were remembered. Past the grant limit Android silently evicts the oldest grants. A clear or
     * discard while the grants are being taken drops the pick, because it would otherwise be saved without its grants.
     */
    int addPicked(List<String> uris,List<Description> descriptions,int grantLimit) {
        int startedIn;
        synchronized(this) { startedIn=generation; }
        Set<String> persisted=grants.persisted();
        Set<String> taken=new LinkedHashSet<>();
        int available=grantLimit-persisted.size(), refused=0, remembered=0;
        List<SavedSet.Entry> media=new ArrayList<>();
        for(int index=0;index<uris.size();index++) {
            String uri=uris.get(index);
            Description description=descriptions.get(index);
            boolean alreadyGranted=persisted.contains(uri), granted=alreadyGranted;
            if(!alreadyGranted && taken.size()<available) {
                granted=grants.take(uri);
                if(granted) taken.add(uri);
                else refused++;
            }
            if(description==null) {
                if(taken.remove(uri)) grants.release(uri);
                continue;
            }
            if(granted) remembered++;
            media.add(new SavedSet.Entry(uri,description.name,description.mime,granted));
        }
        if(refused>0) LOGGER.warning(refused+" picked items cannot be remembered, keeping them for this visit");
        boolean overtaken;
        synchronized(fileLock) {
            synchronized(this) {
                overtaken=generation!=startedIn;
                if(!overtaken) addBatch(media,taken);
            }
            if(!overtaken) saveOrLog();
        }
        if(!overtaken) return remembered;
        LOGGER.info("The set was cleared or discarded during a pick, so the pick was dropped");
        for(String uri : taken) grants.release(uri);
        return 0;
    }

    /** Callers hold fileLock, because the last batch and the entries only change under it. */
    private synchronized int addBatch(List<SavedSet.Entry> batch,Set<String> grantsTaken) {
        List<String> added=new ArrayList<>();
        for(SavedSet.Entry entry : batch)
            if(set.add(entry.uri,entry.name,entry.mime,entry.remembered)==1) added.add(entry.uri);
        lastBatch=added;
        lastBatchGrants=grantsTaken;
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

    /**
     * Releases every persisted grant, not only the set's, because the app persists grants for nothing else. A write
     * that fails changes nothing and throws {@link UncheckedIOException}.
     */
    void clear() {
        try {
            removeAndSave(SavedSet::clear);
        } catch(IOException failure) {
            throw new UncheckedIOException(failure);
        }
        // Grants go last: if the app dies part-way, the next launch finds an empty set and releases the orphans.
        if(unreadableCopy.exists() && !unreadableCopy.delete()) LOGGER.warning("Could not delete the unreadable saved set");
        for(String uri : grants.persisted()) grants.release(uri);
    }

    /**
     * Releases only the grants the batch's pick took. A write that fails changes nothing and throws
     * {@link UncheckedIOException}.
     */
    void discardLastBatch() {
        Set<String> grantsTaken;
        List<String> removed;
        synchronized(fileLock) {
            synchronized(this) { grantsTaken=lastBatchGrants; }
            try {
                removed=removeAndSave(savedSet->savedSet.remove(lastBatch));
            } catch(IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
        // While the unreadable copy exists any grant may belong to it, and only clearing may give those back.
        if(unreadableCopy.exists()) return;
        for(String uri : removed) if(grantsTaken.contains(uri)) grants.release(uri);
    }

    void flush() {
        saveOrLog();
    }

    /** Writes the set as it is. The lines are taken inside the file lock, so an older snapshot never lands last. */
    private void save() throws IOException {
        synchronized(fileLock) {
            List<String> lines;
            synchronized(this) { lines=set.serialise(); }
            write(lines);
        }
    }

    /**
     * Writes the set as the removal will leave it, then applies the removal and starts a new generation. The removal
     * reaches memory only once the file holds it, so a failed write leaves everything as it was. Returns the
     * remembered items removed.
     */
    private List<String> removeAndSave(Function<SavedSet,List<String>> removal) throws IOException {
        synchronized(fileLock) {
            List<String> lines;
            synchronized(this) {
                SavedSet removed=set.copy();
                removal.apply(removed);
                lines=removed.serialise();
            }
            write(lines);
            synchronized(this) {
                List<String> remembered=removal.apply(set);
                generation++;
                lastBatch=Collections.emptyList();
                lastBatchGrants=Collections.emptySet();
                return remembered;
            }
        }
    }

    /** Only {@link #save()} and {@link #removeAndSave} call this, holding fileLock with lines taken inside it. */
    private void write(List<String> lines) throws IOException {
        if(!savingStopped) SavedSet.write(file,lines);
    }

    private void saveOrLog() {
        try {
            save();
        } catch(IOException failure) {
            LOGGER.warning("Could not save the set: "+failure.getClass().getSimpleName());
        }
    }
}
