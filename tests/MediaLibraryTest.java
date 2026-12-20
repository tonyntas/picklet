package uk.picklet.viewer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class MediaLibraryTest {
    private static final String A="content://a/1", B="content://a/2", C="content://a/3";
    private static final String OTHER="content://other/1", REFUSED="content://refused/1";
    private static final MediaLibrary.Description PHOTO=new MediaLibrary.Description("photo.jpg","image/jpeg");
    private static final Logger PICKLET_LOGGER=Logger.getLogger("Picklet");

    public static void main(String[] arguments) throws Exception {
        // On a device these lines reach logcat; here they would only bury the result.
        PICKLET_LOGGER.setLevel(Level.OFF);
        anUnreadableSetKeepsEveryGrant();
        orphanGrantsAreKeptWhileAnUnreadableCopyExists();
        orphanGrantsAreReleasedOtherwise();
        losingEveryGrantAtOnceKeepsTheSet();
        aLostGrantDropsItsItem();
        aSaveQueuedBeforeClearingCannotBringTheSetBack();
        clearingReleasesEveryPersistedGrantAndDeletesTheUnreadableCopy();
        anOldGenerationIsRefused();
        pickingPastTheGrantLimitKeepsExtrasVisitOnly();
        aRefusedGrantStaysVisitOnly();
        pickedItemsThatAreNotMediaGiveTheirGrantBack();
        discardingTheLastBatchReleasesItsGrants();
        sharedItemsAreVisitOnlyAndCanBeDiscarded();
        positionSavesAreCoalesced();
        flushWritesImmediately();
        aFailedClearChangesNothing();
        aFailedDiscardChangesNothing();
        discardingKeepsEveryGrantWhileAnUnreadableCopyExists();
        discardingNeverReleasesAGrantHeldBeforeThePick();
        aClearDuringAPickDropsThePick();
        aFailedSetAsideStopsSaving();
        System.out.println("MediaLibrary PASS");
    }

    private static void anUnreadableSetKeepsEveryGrant() throws IOException {
        File file=savedSetFile();
        Files.write(file.toPath(),"picklet-set 9\n".getBytes(StandardCharsets.UTF_8));
        FakeGrants grants=new FakeGrants(A,B);
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        check(grants.released.isEmpty(),"no grant is released while the set cannot be read");
        check(library.snapshot().entries.isEmpty(),"an unreadable set opens empty");
        check(unreadableCopy(file).exists(),"the unreadable file is kept aside");
        check(!file.exists(),"nothing is written in place of the unreadable file");
    }

    private static void orphanGrantsAreKeptWhileAnUnreadableCopyExists() throws IOException {
        File file=savedSetFile();
        Files.write(unreadableCopy(file).toPath(),"picklet-set 9\n".getBytes(StandardCharsets.UTF_8));
        writeSet(file);
        FakeGrants grants=new FakeGrants(A);
        opened(file,grants,new QueuedExecutor());
        check(grants.released.isEmpty(),"grants may belong to the unreadable copy, so none is released");
    }

    private static void orphanGrantsAreReleasedOtherwise() throws IOException {
        File file=savedSetFile();
        writeSet(file,A);
        FakeGrants grants=new FakeGrants(A,B);
        opened(file,grants,new QueuedExecutor());
        check(grants.released.equals(Arrays.asList(B)),"only the grant outside the set is released");
    }

    private static void losingEveryGrantAtOnceKeepsTheSet() throws IOException {
        File file=savedSetFile();
        writeSet(file,A,B);
        MediaLibrary library=opened(file,new FakeGrants(),new QueuedExecutor());
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(snapshot.entries.size()==2,"every entry is kept when every grant vanished at once");
        check(snapshot.lost==0,"nothing is reported lost");
    }

    private static void aLostGrantDropsItsItem() throws IOException {
        File file=savedSetFile();
        writeSet(file,A,B);
        MediaLibrary library=opened(file,new FakeGrants(A),new QueuedExecutor());
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(uris(snapshot.entries).equals(Arrays.asList(A)),"the item without a grant is dropped");
        check(snapshot.lost==1,"one item is reported lost");
        check(library.snapshot().lost==0,"the loss is reported once");
        check(SavedSet.load(file).size()==1,"the loss is saved");
    }

    private static void aSaveQueuedBeforeClearingCannotBringTheSetBack() throws IOException {
        File file=savedSetFile();
        FakeGrants grants=new FakeGrants();
        QueuedExecutor writer=new QueuedExecutor();
        MediaLibrary library=opened(file,grants,writer);
        library.addPicked(Arrays.asList(A,B),Arrays.asList(PHOTO,PHOTO),10);
        library.rememberPosition(1);
        library.clear();
        writer.runAll();
        MediaLibrary reopened=opened(file,grants,new QueuedExecutor());
        check(reopened.snapshot().entries.isEmpty(),"the cleared set stays cleared after a relaunch");
        check(grants.persisted.isEmpty() && grants.released.containsAll(Arrays.asList(A,B)),"every grant is released");
    }

    private static void clearingReleasesEveryPersistedGrantAndDeletesTheUnreadableCopy() throws IOException {
        File file=savedSetFile();
        Files.write(unreadableCopy(file).toPath(),"picklet-set 9\n".getBytes(StandardCharsets.UTF_8));
        writeSet(file,A);
        FakeGrants grants=new FakeGrants(A,OTHER);
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        int generation=library.snapshot().generation;
        library.clear();
        check(grants.released.containsAll(Arrays.asList(A,OTHER)),"grants inside and outside the set are released");
        check(grants.persisted.isEmpty(),"no grant is left");
        check(!unreadableCopy(file).exists(),"the unreadable copy is deleted");
        check(library.snapshot().generation==generation+1,"clearing starts a new generation");
        check(SavedSet.load(file).size()==0,"an empty set is saved");
    }

    private static void anOldGenerationIsRefused() throws IOException {
        MediaLibrary library=opened(savedSetFile(),new FakeGrants(),new QueuedExecutor());
        library.addPicked(Arrays.asList(A),Arrays.asList(PHOTO),10);
        int generation=library.snapshot().generation;
        check(library.uriAt(0,generation).equals(A),"the current generation finds its item");
        library.clear();
        library.addPicked(Arrays.asList(B),Arrays.asList(PHOTO),10);
        expectStale(()->library.uriAt(0,generation),"an earlier generation is refused");
        int current=library.snapshot().generation;
        expectStale(()->library.uriAt(1,current),"an index past the end is refused");
        expectStale(()->library.uriAt(-1,current),"a negative index is refused");
    }

    private static void pickingPastTheGrantLimitKeepsExtrasVisitOnly() throws IOException {
        String x="content://x/1", p="content://p/1", q="content://q/1", r="content://r/1";
        File file=savedSetFile();
        writeSet(file,x);
        FakeGrants grants=new FakeGrants(x);
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        int remembered=library.addPicked(Arrays.asList(x,p,q,r),Arrays.asList(PHOTO,PHOTO,PHOTO,PHOTO),3);
        check(remembered==3,"an item already granted does not use up the limit, remembered "+remembered);
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(snapshot.visitOnly==1,"one item is past the limit");
        check(!snapshot.entries.get(3).remembered && snapshot.entries.get(3).uri.equals(r),"the last item is visit-only");
        check(!grants.persisted.contains(r),"no grant is taken past the limit");
    }

    private static void aRefusedGrantStaysVisitOnly() throws IOException {
        MediaLibrary library=opened(savedSetFile(),new FakeGrants(),new QueuedExecutor());
        check(library.addPicked(Arrays.asList(REFUSED),Arrays.asList(PHOTO),10)==0,"a refused grant is not remembered");
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(snapshot.entries.size()==1 && !snapshot.entries.get(0).remembered,"the item stays for this visit");
        check(snapshot.visitOnly==1,"the item counts as visit-only");
    }

    private static void pickedItemsThatAreNotMediaGiveTheirGrantBack() throws IOException {
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(savedSetFile(),grants,new QueuedExecutor());
        int remembered=library.addPicked(Arrays.asList(A,B),Arrays.asList(PHOTO,null),10);
        check(remembered==1,"only the photo is remembered");
        check(grants.released.equals(Arrays.asList(B)) && !grants.persisted.contains(B),"the other item's grant is released");
        check(uris(library.snapshot().entries).equals(Arrays.asList(A)),"the other item is not added");
    }

    private static void discardingTheLastBatchReleasesItsGrants() throws IOException {
        File file=savedSetFile();
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        library.addPicked(Arrays.asList(A),Arrays.asList(PHOTO),10);
        library.addPicked(Arrays.asList(B,C),Arrays.asList(PHOTO,PHOTO),10);
        int generation=library.snapshot().generation;
        library.discardLastBatch();
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(uris(snapshot.entries).equals(Arrays.asList(A)),"only the earlier batch is left");
        check(grants.released.equals(Arrays.asList(B,C)),"the discarded batch's grants are released");
        check(snapshot.generation==generation+1,"discarding starts a new generation");
        check(uris(SavedSet.load(file).entries()).equals(Arrays.asList(A)),"the discard is saved");
    }

    private static void sharedItemsAreVisitOnlyAndCanBeDiscarded() throws IOException {
        File file=savedSetFile();
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        library.addPicked(Arrays.asList(A),Arrays.asList(PHOTO),10);
        library.holdShare(Arrays.asList(B,C));
        check(library.pendingShareCount()==2,"the share waits for the page");
        List<String> shared=library.takeShare();
        check(shared.equals(Arrays.asList(B,C)) && library.pendingShareCount()==0,"taking the share empties it");
        check(library.addShared(shared,Arrays.asList(PHOTO,null))==1,"only the photo is new");
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(uris(snapshot.entries).equals(Arrays.asList(A,B)) && snapshot.visitOnly==1,"the shared photo is visit-only");
        check(grants.persisted.equals(new HashSet<>(Arrays.asList(A))),"no grant is taken for a share");
        library.discardLastBatch();
        check(uris(library.snapshot().entries).equals(Arrays.asList(A)),"discarding removes the shared batch");
        library.holdShare(Arrays.asList(C));
        library.dropShare();
        check(library.takeShare().isEmpty(),"a dropped share is gone");
    }

    private static void positionSavesAreCoalesced() throws IOException {
        File file=savedSetFile();
        QueuedExecutor writer=new QueuedExecutor();
        MediaLibrary library=opened(file,new FakeGrants(),writer);
        library.addPicked(Arrays.asList(A,B,C),Arrays.asList(PHOTO,PHOTO,PHOTO),10);
        library.rememberPosition(0);
        library.rememberPosition(2);
        library.rememberPosition(1);
        check(writer.tasks.size()==1,"three position changes queue one save, queued "+writer.tasks.size());
        writer.runAll();
        check(SavedSet.load(file).position()==1,"the last position is saved");
        library.rememberPosition(2);
        check(writer.tasks.size()==1,"a later position change queues a new save");
    }

    private static void flushWritesImmediately() throws IOException {
        File file=savedSetFile();
        MediaLibrary library=opened(file,new FakeGrants(),new QueuedExecutor());
        library.addPicked(Arrays.asList(A,B),Arrays.asList(PHOTO,PHOTO),10);
        library.rememberPosition(1);
        library.flush();
        check(SavedSet.load(file).position()==1,"flushing saves the position without waiting for the writer");
    }

    private static void aFailedClearChangesNothing() throws IOException {
        File file=savedSetFile();
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        library.addPicked(Arrays.asList(A,B),Arrays.asList(PHOTO,PHOTO),10);
        int generation=library.snapshot().generation;
        blockWrites(file);
        expectFailure(library::clear,"a clear that cannot be saved reports the failure");
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(uris(snapshot.entries).equals(Arrays.asList(A,B)),"the set is unchanged in memory");
        check(snapshot.generation==generation,"the generation is unchanged");
        check(grants.released.isEmpty(),"no grant is released");
        unblockWrites(file);
        library.flush();
        check(SavedSet.load(file).size()==2,"a later save still writes the set");
    }

    private static void aFailedDiscardChangesNothing() throws IOException {
        File file=savedSetFile();
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        library.addPicked(Arrays.asList(A),Arrays.asList(PHOTO),10);
        library.addPicked(Arrays.asList(B),Arrays.asList(PHOTO),10);
        int generation=library.snapshot().generation;
        blockWrites(file);
        expectFailure(library::discardLastBatch,"a discard that cannot be saved reports the failure");
        MediaLibrary.Snapshot snapshot=library.snapshot();
        check(uris(snapshot.entries).equals(Arrays.asList(A,B)),"the set is unchanged in memory");
        check(snapshot.generation==generation,"the generation is unchanged");
        check(grants.released.isEmpty(),"no grant is released");
        unblockWrites(file);
        library.discardLastBatch();
        check(uris(library.snapshot().entries).equals(Arrays.asList(A)),"the batch can still be discarded");
        check(grants.released.equals(Arrays.asList(B)),"the batch's grant is released once the discard is saved");
    }

    private static void discardingKeepsEveryGrantWhileAnUnreadableCopyExists() throws IOException {
        String x="content://x/1", y="content://y/1";
        File file=savedSetFile();
        Files.write(unreadableCopy(file).toPath(),"picklet-set 9\n".getBytes(StandardCharsets.UTF_8));
        writeSet(file);
        FakeGrants grants=new FakeGrants(x);
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        library.addPicked(Arrays.asList(x,y),Arrays.asList(PHOTO,PHOTO),10);
        library.discardLastBatch();
        check(library.snapshot().entries.isEmpty(),"the batch is discarded");
        check(grants.released.isEmpty(),"no grant is released while the unreadable copy may need it");
    }

    private static void discardingNeverReleasesAGrantHeldBeforeThePick() throws IOException {
        String x="content://x/1", y="content://y/1";
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(savedSetFile(),grants,new QueuedExecutor());
        grants.persisted.add(x);
        library.addPicked(Arrays.asList(x,y),Arrays.asList(PHOTO,PHOTO),10);
        library.discardLastBatch();
        check(grants.released.equals(Arrays.asList(y)),"only the grant the pick took is released");
    }

    private static void aClearDuringAPickDropsThePick() throws IOException {
        File file=savedSetFile();
        FakeGrants grants=new FakeGrants();
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        grants.interruptAfterTaking(B,library::clear);
        int remembered=library.addPicked(Arrays.asList(A,B,C),Arrays.asList(PHOTO,PHOTO,PHOTO),10);
        check(remembered==0,"a pick overtaken by a clear remembers nothing");
        check(library.snapshot().entries.isEmpty(),"the cleared set stays empty");
        check(grants.released.containsAll(Arrays.asList(A,B,C)) && grants.persisted.isEmpty(),"the pick's grants are released");
        check(SavedSet.load(file).size()==0,"the saved set stays empty");
    }

    private static void aFailedSetAsideStopsSaving() throws IOException {
        File file=savedSetFile();
        Files.write(file.toPath(),"picklet-set 9\n".getBytes(StandardCharsets.UTF_8));
        File blocker=unreadableCopy(file);
        check(blocker.mkdir(),"the test can put a directory where the copy goes");
        File inside=new File(blocker,"inside");
        check(inside.createNewFile(),"the test can fill the directory");
        inside.deleteOnExit();
        FakeGrants grants=new FakeGrants(A);
        MediaLibrary library=opened(file,grants,new QueuedExecutor());
        library.addPicked(Arrays.asList(B),Arrays.asList(PHOTO),10);
        library.rememberPosition(0);
        library.flush();
        check(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8).equals("picklet-set 9\n"),
                "the unreadable file is never overwritten");
        check(grants.released.isEmpty(),"no grant is released");
    }

    /** A directory where the temporary file goes makes every write fail. */
    private static void blockWrites(File file) {
        check(temporaryFile(file).mkdir(),"the test can block writes");
    }

    private static void unblockWrites(File file) {
        check(temporaryFile(file).delete(),"the test can unblock writes");
    }

    private static File temporaryFile(File file) {
        return new File(file.getParentFile(),file.getName()+".tmp");
    }

    private static MediaLibrary opened(File file,FakeGrants grants,Executor writer) {
        MediaLibrary library=new MediaLibrary(file,grants,writer);
        library.open();
        return library;
    }

    private static void writeSet(File file,String... uris) throws IOException {
        SavedSet set=SavedSet.load(file);
        for(String uri : uris) set.add(uri,"photo.jpg","image/jpeg",true);
        SavedSet.write(file,set.serialise());
    }

    private static List<String> uris(List<SavedSet.Entry> entries) {
        List<String> uris=new ArrayList<>();
        for(SavedSet.Entry entry : entries) uris.add(entry.uri);
        return uris;
    }

    private static File savedSetFile() throws IOException {
        File directory=Files.createTempDirectory("picklet-library").toFile();
        directory.deleteOnExit();
        File file=new File(directory,"saved-set");
        file.deleteOnExit();
        unreadableCopy(file).deleteOnExit();
        temporaryFile(file).deleteOnExit();
        return file;
    }

    private static File unreadableCopy(File file) {
        return new File(file.getParentFile(),file.getName()+".unreadable");
    }

    private interface Lookup {
        String run() throws IOException;
    }

    private static void expectStale(Lookup lookup,String description) throws IOException {
        try {
            lookup.run();
        } catch(MediaLibrary.StaleReference expected) {
            return;
        }
        throw new AssertionError(description);
    }

    private static void expectFailure(Runnable action,String description) {
        try {
            action.run();
        } catch(UncheckedIOException expected) {
            return;
        }
        throw new AssertionError(description);
    }

    private static void check(boolean condition,String description) {
        if(!condition) throw new AssertionError(description);
    }

    private static final class FakeGrants implements MediaLibrary.Grants {
        final Set<String> persisted=new LinkedHashSet<>();
        final List<String> released=new ArrayList<>();
        private String interruptingUri;
        private Runnable interruption;

        FakeGrants(String... uris) {
            persisted.addAll(Arrays.asList(uris));
        }

        void interruptAfterTaking(String uri,Runnable action) {
            interruptingUri=uri;
            interruption=action;
        }

        @Override public Set<String> persisted() {
            return new LinkedHashSet<>(persisted);
        }

        @Override public boolean take(String uri) {
            if(uri.startsWith("content://refused/")) return false;
            persisted.add(uri);
            if(uri.equals(interruptingUri)) interruption.run();
            return true;
        }

        @Override public void release(String uri) {
            persisted.remove(uri);
            released.add(uri);
        }
    }

    private static final class QueuedExecutor implements Executor {
        final List<Runnable> tasks=new ArrayList<>();

        @Override public void execute(Runnable task) {
            tasks.add(task);
        }

        void runAll() {
            while(!tasks.isEmpty()) tasks.remove(0).run();
        }
    }
}
